import asyncio
import httpx
from fastapi.testclient import TestClient

from app.config import Settings
from app.llm import GeminiLlmClient, OllamaLlmClient, create_llm_client
from app.main import create_app
from app.repository import BookVectorRecord, SimilarBookMatch
from app.service import RagLibraryService


class FakeEmbedder:
    model_name = "fake-miniLM-384"

    def embed_texts(self, texts: list[str]) -> list[list[float]]:
        return [[1.0 if "1984" in t else 0.1, 0.0, 0.0] for t in texts]

    def embed_query(self, text: str) -> list[float]:
        if "baskıcı" in text or "devlet" in text:
            return [1.0, 0.0, 0.0]
        return [0.0, 1.0, 0.0]


class FakeRepository:
    def __init__(self, initial: list[BookVectorRecord] | None = None):
        self.rows: list[BookVectorRecord] = list(initial or [])

    def count(self) -> int:
        return len(self.rows)

    def replace_all_books(self, rows: list[BookVectorRecord]) -> int:
        self.rows = list(rows)
        return len(self.rows)

    def search_similar(self, query_vector: list[float], limit: int = 3) -> list[SimilarBookMatch]:
        matches = []
        for row in self.rows:
            sim = 0.85 if (query_vector[0] > 0.5 and row.embedding[0] > 0.5) else 0.15
            matches.append(
                SimilarBookMatch(
                    book_id=row.book_id,
                    title=row.title,
                    author=row.author,
                    category=row.category,
                    publish_year=row.publish_year,
                    stock=row.stock,
                    total_copies=row.total_copies,
                    similarity=sim,
                )
            )
        matches.sort(key=lambda m: m.similarity, reverse=True)
        return matches[:limit]


class FakeLlm:
    provider_name = "fake"
    model_name = "fake-llm"

    def __init__(self, configured: bool = True, fail: bool = False):
        self._configured = configured
        self._fail = fail
        self.called = 0

    @property
    def is_configured(self) -> bool:
        return self._configured

    async def generate_answer(self, question: str, sources: list[SimilarBookMatch]) -> tuple[str, bool]:
        self.called += 1
        if not self._configured or self._fail:
            return f"Özet: {sources[0].title}", False
        return f"Gemini önerisi: {sources[0].title} (rafta {sources[0].stock} adet).", True


class FakeCatalogClient:
    def __init__(self, live_stock: int = 4):
        self.live_stock = live_stock

    async def fetch_all_books(self, correlation_id: str | None = None) -> list[dict]:
        return [
            {
                "id": 2,
                "title": "1984",
                "author": "George Orwell",
                "category": "Distopya",
                "publishYear": 1949,
                "stock": self.live_stock,
                "totalCopies": 5,
            }
        ]

    async def fetch_book_by_id(self, book_id: int, correlation_id: str | None = None) -> dict | None:
        return {"id": book_id, "stock": self.live_stock, "totalCopies": 5}


def _test_settings() -> Settings:
    return Settings(
        postgres_host="localhost",
        postgres_port=5432,
        postgres_db="aidb",
        postgres_user="u",
        postgres_password="p",
        book_service_url="http://book-service:8081",
        gateway_secret="test-gateway-secret",
        internal_api_secret="test-internal-secret",
        gemini_api_key="fake-key",
        gemini_model="gemini-2.5-flash",
        embedding_model="fake-miniLM-384",
        similarity_threshold=0.38,
    )


def _sample_record() -> BookVectorRecord:
    return BookVectorRecord(
        book_id=2,
        title="1984",
        author="George Orwell",
        category="Distopya",
        publish_year=1949,
        stock=2,
        total_copies=5,
        content="1984 - George Orwell - Distopya",
        embedding=[1.0, 0.0, 0.0],
    )


def test_health_is_public():
    service = RagLibraryService(FakeEmbedder(), FakeRepository(), FakeLlm(), FakeCatalogClient())
    client = TestClient(create_app(_test_settings(), service))

    resp = client.get("/health")
    assert resp.status_code == 200
    assert resp.json()["status"] == "UP"


def test_api_requires_gateway_secret_and_includes_correlation_id():
    service = RagLibraryService(FakeEmbedder(), FakeRepository(), FakeLlm(), FakeCatalogClient())
    client = TestClient(create_app(_test_settings(), service))

    resp = client.post(
        "/api/ai/ask",
        json={"question": "baskıcı devlet kitabı"},
        headers={"X-Correlation-Id": "cid-ai-403"},
    )
    assert resp.status_code == 403
    assert resp.json()["correlationId"] == "cid-ai-403"


def test_ask_returns_grounded_gemini_answer_and_live_stock():
    llm = FakeLlm(configured=True)
    service = RagLibraryService(FakeEmbedder(), FakeRepository([_sample_record()]), llm, FakeCatalogClient(live_stock=4))
    client = TestClient(create_app(_test_settings(), service))

    resp = client.post(
        "/api/ai/ask",
        json={"question": "baskıcı devlet anlatan kitap"},
        headers={"X-Gateway-Secret": "test-gateway-secret", "X-Correlation-Id": "cid-ask-1"},
    )
    assert resp.status_code == 200
    data = resp.json()
    assert data["llmUsed"] is True
    assert "1984" in data["answer"]
    assert data["sources"][0]["stock"] == 4
    assert data["correlationId"] == "cid-ask-1"
    assert llm.called == 1


def test_ask_below_threshold_skips_llm():
    llm = FakeLlm(configured=True)
    service = RagLibraryService(FakeEmbedder(), FakeRepository([_sample_record()]), llm, FakeCatalogClient())
    client = TestClient(create_app(_test_settings(), service))

    resp = client.post(
        "/api/ai/ask",
        json={"question": "yemek tarifleri"},
        headers={"X-Gateway-Secret": "test-gateway-secret"},
    )
    assert resp.status_code == 200
    data = resp.json()
    assert data["sources"] == []
    assert data["llmUsed"] is False
    assert "bulunamadı" in data["answer"]
    assert llm.called == 0


def test_ask_without_gemini_key_falls_back_gracefully():
    llm = FakeLlm(configured=False)
    service = RagLibraryService(FakeEmbedder(), FakeRepository([_sample_record()]), llm, FakeCatalogClient())
    client = TestClient(create_app(_test_settings(), service))

    resp = client.post(
        "/api/ai/ask",
        json={"question": "baskıcı devlet"},
        headers={"X-Gateway-Secret": "test-gateway-secret"},
    )
    assert resp.status_code == 200
    assert resp.json()["llmUsed"] is False
    assert len(resp.json()["sources"]) == 1


def test_sync_indexes_books_from_catalog():
    repo = FakeRepository()
    service = RagLibraryService(FakeEmbedder(), repo, FakeLlm(), FakeCatalogClient(live_stock=5))
    client = TestClient(create_app(_test_settings(), service))

    resp = client.post("/api/ai/sync", headers={"X-Gateway-Secret": "test-gateway-secret"})
    assert resp.status_code == 200
    assert resp.json()["syncedBooks"] == 1
    assert repo.count() == 1


def test_status_returns_index_and_model_info():
    service = RagLibraryService(FakeEmbedder(), FakeRepository([_sample_record()]), FakeLlm(configured=True), FakeCatalogClient())
    client = TestClient(create_app(_test_settings(), service))

    resp = client.get("/api/ai/status", headers={"X-Gateway-Secret": "test-gateway-secret"})
    assert resp.status_code == 200
    assert resp.json()["indexedBooks"] == 1
    assert resp.json()["embeddingModel"] == "fake-miniLM-384"
    assert resp.json()["llmConfigured"] is True
    assert resp.json()["llmProvider"] == "fake"
    assert resp.json()["llmModel"] == "fake-llm"


def test_create_llm_client_selects_ollama_or_gemini():
    ollama_client = create_llm_client(
        provider="ollama",
        gemini_api_key="g-key",
        gemini_model="gemini-2.5-flash",
        ollama_base_url="http://localhost:11434/",
        ollama_model="qwen2.5:3b",
    )
    assert isinstance(ollama_client, OllamaLlmClient)
    assert ollama_client.provider_name == "ollama"
    assert ollama_client.model_name == "qwen2.5:3b"
    assert ollama_client.is_configured is True

    gemini_client = create_llm_client(
        provider="gemini",
        gemini_api_key="g-key",
        gemini_model="gemini-2.5-flash",
        ollama_base_url="http://localhost:11434",
        ollama_model="qwen2.5:3b",
    )
    assert isinstance(gemini_client, GeminiLlmClient)
    assert gemini_client.provider_name == "gemini"
    assert gemini_client.model_name == "gemini-2.5-flash"

    fallback_client = create_llm_client(
        provider="bilinmeyen",
        gemini_api_key="g-key",
        gemini_model="gemini-2.5-flash",
        ollama_base_url="http://localhost:11434",
        ollama_model="qwen2.5:3b",
    )
    assert isinstance(fallback_client, GeminiLlmClient)


def test_ollama_client_returns_answer_on_success(monkeypatch):
    captured = {}

    async def fake_post(self, url, json=None, **kwargs):
        captured["url"] = url
        captured["json"] = json
        return httpx.Response(200, json={"response": "1984 kitabını önerebilirim, rafta 4 adet mevcut."})

    monkeypatch.setattr(httpx.AsyncClient, "post", fake_post)
    client = OllamaLlmClient(base_url="http://localhost:11434/", model="qwen2.5:3b")
    source = SimilarBookMatch(
        book_id=2,
        title="1984",
        author="George Orwell",
        category="Distopya",
        publish_year=1949,
        stock=4,
        total_copies=5,
        similarity=0.85,
    )

    answer, llm_used = asyncio.run(client.generate_answer("baskıcı devlet kitabı", [source]))
    assert llm_used is True
    assert "1984" in answer
    assert captured["url"] == "http://localhost:11434/api/generate"
    assert captured["json"]["model"] == "qwen2.5:3b"
    assert captured["json"]["stream"] is False


def test_ollama_client_falls_back_on_error_and_exception(monkeypatch):
    source = SimilarBookMatch(
        book_id=2,
        title="1984",
        author="George Orwell",
        category="Distopya",
        publish_year=1949,
        stock=4,
        total_copies=5,
        similarity=0.85,
    )
    client = OllamaLlmClient(base_url="http://localhost:11434", model="qwen2.5:3b")

    async def fake_post_500(self, url, json=None, **kwargs):
        return httpx.Response(500, json={"error": "model yuklenemedi"})

    monkeypatch.setattr(httpx.AsyncClient, "post", fake_post_500)
    answer_500, used_500 = asyncio.run(client.generate_answer("1984 var mı", [source]))
    assert used_500 is False
    assert "1984" in answer_500

    async def fake_post_error(self, url, json=None, **kwargs):
        raise httpx.ConnectError("connection refused")

    monkeypatch.setattr(httpx.AsyncClient, "post", fake_post_error)
    answer_err, used_err = asyncio.run(client.generate_answer("1984 var mı", [source]))
    assert used_err is False
    assert "1984" in answer_err
