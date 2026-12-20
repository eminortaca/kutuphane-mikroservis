from contextlib import asynccontextmanager
from datetime import datetime
import hmac
import logging
import uuid
from fastapi import FastAPI, Request
from fastapi.responses import JSONResponse
from pydantic import BaseModel, Field

from app.config import Settings
from app.embedding import LocalSentenceTransformerEmbedder
from app.llm import create_llm_client
from app.repository import PgVectorBookRepository
from app.service import BookCatalogClient, RagLibraryService

logging.basicConfig(level=logging.INFO, format="%(levelname)s [%(name)s] %(message)s")
logger = logging.getLogger("ai-service")


class AskRequest(BaseModel):
    question: str = Field(..., min_length=2, max_length=500)
    topK: int = Field(default=3, ge=1, le=5)


def _error_response(status: int, error: str, message: str, correlation_id: str | None) -> JSONResponse:
    return JSONResponse(
        status_code=status,
        content={
            "status": status,
            "error": error,
            "message": message,
            "timestamp": datetime.now().isoformat(timespec="seconds"),
            "correlationId": correlation_id,
        },
    )


def create_app(settings: Settings | None = None, rag_service: RagLibraryService | None = None) -> FastAPI:
    cfg = settings or Settings.from_env()

    @asynccontextmanager
    async def lifespan(app_instance: FastAPI):
        if rag_service is None:
            repo = PgVectorBookRepository(
                host=cfg.postgres_host,
                port=cfg.postgres_port,
                dbname=cfg.postgres_db,
                user=cfg.postgres_user,
                password=cfg.postgres_password,
            )
            try:
                repo.ensure_schema()
            except Exception as ex:
                logger.warning("Başlangıçta pgvector şeması hazırlanamadı: %s", ex)

            embedder = LocalSentenceTransformerEmbedder(cfg.embedding_model)
            llm_client = create_llm_client(
                provider=cfg.llm_provider,
                gemini_api_key=cfg.gemini_api_key,
                gemini_model=cfg.gemini_model,
                ollama_base_url=cfg.ollama_base_url,
                ollama_model=cfg.ollama_model,
            )
            catalog_client = BookCatalogClient(cfg.book_service_url, cfg.internal_api_secret)
            app_instance.state.rag = RagLibraryService(
                embedder=embedder,
                repository=repo,
                llm_client=llm_client,
                catalog_client=catalog_client,
                similarity_threshold=cfg.similarity_threshold,
            )
        else:
            app_instance.state.rag = rag_service
        yield

    app = FastAPI(title="Kutuphane AI Service (RAG)", version="1.0.0", lifespan=lifespan)
    if rag_service is not None:
        app.state.rag = rag_service

    @app.middleware("http")
    async def gateway_and_correlation_middleware(request: Request, call_next):
        correlation_id = (request.headers.get("X-Correlation-Id") or "").strip() or str(uuid.uuid4())
        request.state.correlation_id = correlation_id

        if request.url.path.startswith("/api"):
            incoming_secret = request.headers.get("X-Gateway-Secret")
            if not incoming_secret or not cfg.gateway_secret or not hmac.compare_digest(
                incoming_secret.encode("utf-8"), cfg.gateway_secret.encode("utf-8")
            ):
                resp = _error_response(
                    403,
                    "Forbidden",
                    "Doğrudan servis erişimi yasaktır; istekler API Gateway üzerinden yapılmalıdır!",
                    correlation_id,
                )
                resp.headers["X-Correlation-Id"] = correlation_id
                return resp

        response = await call_next(request)
        response.headers["X-Correlation-Id"] = correlation_id
        return response

    @app.get("/health")
    async def health():
        return {"status": "UP"}

    @app.get("/api/ai/status")
    async def status():
        return app.state.rag.get_status()

    @app.post("/api/ai/ask")
    async def ask(payload: AskRequest, request: Request):
        cid = getattr(request.state, "correlation_id", None)
        result = await app.state.rag.ask(payload.question.strip(), top_k=payload.topK, correlation_id=cid)
        return {
            "answer": result.answer,
            "llmUsed": result.llm_used,
            "llmProvider": result.llm_provider,
            "llmModel": result.llm_model,
            "indexedBooks": result.indexed_count,
            "correlationId": cid,
            "sources": [
                {
                    "bookId": s.book_id,
                    "title": s.title,
                    "author": s.author,
                    "category": s.category,
                    "publishYear": s.publish_year,
                    "stock": s.stock,
                    "totalCopies": s.total_copies,
                    "similarity": round(s.similarity, 4),
                }
                for s in result.sources
            ],
        }

    @app.post("/api/ai/sync")
    async def sync(request: Request):
        cid = getattr(request.state, "correlation_id", None)
        try:
            synced = await app.state.rag.sync_books(correlation_id=cid)
            return {
                "syncedBooks": synced,
                "message": f"{synced} kitap vektör indeksine senkronize edildi.",
                "correlationId": cid,
            }
        except Exception as ex:
            logger.error("Kitap senkronizasyon hatası: %s", ex)
            return _error_response(
                503,
                "Service Unavailable",
                "Kitap kataloğu senkronize edilemedi; Book-Service veya pgvector erişilemiyor.",
                cid,
            )

    return app


app = create_app()
