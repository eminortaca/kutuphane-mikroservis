from dataclasses import dataclass
import logging
import httpx

from app.embedding import TextEmbedder, build_book_document
from app.llm import LlmClient
from app.repository import BookVectorRecord, SimilarBookMatch

logger = logging.getLogger("ai-service.service")


@dataclass
class AskResult:
    answer: str
    sources: list[SimilarBookMatch]
    llm_used: bool
    indexed_count: int
    llm_provider: str | None = None
    llm_model: str | None = None


class BookCatalogClient:
    """book-service iç uçlarından (/internal/books) X-Internal-Secret ile katalog ve canlı stok okur."""

    def __init__(self, base_url: str, internal_secret: str):
        self._base_url = base_url.rstrip("/")
        self._internal_secret = internal_secret

    async def fetch_all_books(self, correlation_id: str | None = None) -> list[dict]:
        headers = {"X-Internal-Secret": self._internal_secret}
        if correlation_id:
            headers["X-Correlation-Id"] = correlation_id
        async with httpx.AsyncClient(timeout=5.0) as client:
            response = await client.get(f"{self._base_url}/internal/books", headers=headers)
            response.raise_for_status()
            return response.json()

    async def fetch_book_by_id(self, book_id: int, correlation_id: str | None = None) -> dict | None:
        headers = {"X-Internal-Secret": self._internal_secret}
        if correlation_id:
            headers["X-Correlation-Id"] = correlation_id
        try:
            async with httpx.AsyncClient(timeout=1.5) as client:
                response = await client.get(f"{self._base_url}/internal/books/{book_id}", headers=headers)
                if response.status_code == 200:
                    return response.json()
        except Exception as ex:
            logger.debug("Canlı stok sorgusu atlandı (book_id=%s): %s", book_id, ex)
        return None


class RagLibraryService:
    """Retrieval (Embedding + pgvector) ve Augmented Generation (Gemini / Ollama) adımlarını orkestre eder."""

    def __init__(
        self,
        embedder: TextEmbedder,
        repository,
        llm_client: LlmClient,
        catalog_client: BookCatalogClient,
        similarity_threshold: float = 0.38,
    ):
        self._embedder = embedder
        self._repository = repository
        self._llm_client = llm_client
        self._catalog_client = catalog_client
        self._threshold = similarity_threshold

    async def sync_books(self, correlation_id: str | None = None) -> int:
        books = await self._catalog_client.fetch_all_books(correlation_id=correlation_id)
        if not books:
            return self._repository.replace_all_books([])

        documents = [build_book_document(b) for b in books]
        vectors = self._embedder.embed_texts(documents)

        records = []
        for book, doc, vec in zip(books, documents, vectors):
            records.append(
                BookVectorRecord(
                    book_id=int(book["id"]),
                    title=str(book.get("title") or ""),
                    author=str(book.get("author") or ""),
                    category=book.get("category"),
                    publish_year=book.get("publishYear"),
                    stock=int(book.get("stock") or 0),
                    total_copies=int(book.get("totalCopies") or book.get("stock") or 0),
                    content=doc,
                    embedding=vec,
                )
            )
        synced = self._repository.replace_all_books(records)
        logger.info("Kitap vektör indeksi güncellendi: %s kitap", synced)
        return synced

    async def ask(self, question: str, top_k: int = 3, correlation_id: str | None = None) -> AskResult:
        indexed_count = self._repository.count()
        if indexed_count == 0:
            try:
                indexed_count = await self.sync_books(correlation_id=correlation_id)
            except Exception as ex:
                logger.warning("Otomatik indeks senkronizasyonu başarısız: %s", ex)

        if indexed_count == 0:
            return AskResult(
                answer="Henüz indekslenmiş kitap bulunmuyor. Lütfen daha sonra tekrar deneyin veya indeksi güncelleyin.",
                sources=[],
                llm_used=False,
                indexed_count=0,
            )

        safe_top_k = min(max(1, top_k), 5)
        query_vector = self._embedder.embed_query(question)
        candidates = self._repository.search_similar(query_vector, limit=safe_top_k)
        relevant = [c for c in candidates if c.similarity >= self._threshold]

        if not relevant:
            return AskResult(
                answer="Kütüphanemizde bu soruyla eşleşen bir kitap bulunamadı. Farklı kelimelerle tekrar deneyebilirsiniz.",
                sources=[],
                llm_used=False,
                indexed_count=indexed_count,
            )

        # Bulunan kaynakların stok bilgisini book-service'ten canlı tazele
        for item in relevant:
            live_book = await self._catalog_client.fetch_book_by_id(item.book_id, correlation_id=correlation_id)
            if live_book is not None:
                item.stock = int(live_book.get("stock", item.stock))
                item.total_copies = int(live_book.get("totalCopies", item.total_copies))

        reply = await self._llm_client.generate_answer(question, relevant)
        return AskResult(
            answer=reply.text,
            sources=relevant,
            llm_used=reply.llm_used,
            indexed_count=indexed_count,
            llm_provider=reply.provider,
            llm_model=reply.model,
        )

    def get_status(self) -> dict:
        return {
            "indexedBooks": self._repository.count(),
            "embeddingModel": self._embedder.model_name,
            "llmConfigured": self._llm_client.is_configured,
            "llmProvider": getattr(self._llm_client, "provider_name", "unknown"),
            "llmModel": getattr(self._llm_client, "model_name", ""),
        }
