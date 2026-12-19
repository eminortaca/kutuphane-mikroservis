from dataclasses import dataclass
from pathlib import Path
import os


def _load_root_env() -> None:
    """Yerel geliştirmede kök .env dosyası varsa ortam değişkenlerine yükler (mevcutları ezmez)."""
    env_path = Path(__file__).resolve().parents[2] / ".env"
    if not env_path.exists():
        return
    for raw_line in env_path.read_text(encoding="utf-8").splitlines():
        line = raw_line.strip()
        if not line or line.startswith("#") or "=" not in line:
            continue
        key, value = line.split("=", 1)
        os.environ.setdefault(key.strip(), value.strip())


@dataclass(frozen=True)
class Settings:
    postgres_host: str
    postgres_port: int
    postgres_db: str
    postgres_user: str
    postgres_password: str
    book_service_url: str
    gateway_secret: str
    internal_api_secret: str
    gemini_api_key: str
    gemini_model: str
    embedding_model: str
    similarity_threshold: float
    llm_provider: str = "gemini"
    ollama_base_url: str = "http://localhost:11434"
    ollama_model: str = "qwen2.5:3b"

    @classmethod
    def from_env(cls) -> "Settings":
        _load_root_env()
        return cls(
            postgres_host=os.getenv("POSTGRES_HOST", "localhost"),
            postgres_port=int(os.getenv("POSTGRES_PORT", "5432")),
            postgres_db=os.getenv("POSTGRES_DB", "aidb"),
            postgres_user=os.getenv("POSTGRES_USER", ""),
            postgres_password=os.getenv("POSTGRES_PASSWORD", ""),
            book_service_url=os.getenv("BOOK_SERVICE_URL", "http://localhost:8081"),
            gateway_secret=os.getenv("GATEWAY_SECRET", ""),
            internal_api_secret=os.getenv("INTERNAL_API_SECRET", ""),
            gemini_api_key=os.getenv("GEMINI_API_KEY", "").strip(),
            gemini_model=os.getenv("GEMINI_MODEL", "gemini-2.5-flash").strip() or "gemini-2.5-flash",
            embedding_model=os.getenv("EMBEDDING_MODEL", "paraphrase-multilingual-MiniLM-L12-v2"),
            similarity_threshold=float(os.getenv("SIMILARITY_THRESHOLD", "0.38")),
            llm_provider=(os.getenv("LLM_PROVIDER", "gemini").strip().lower() or "gemini"),
            ollama_base_url=(
                os.getenv("OLLAMA_BASE_URL", "http://localhost:11434").strip().rstrip("/")
                or "http://localhost:11434"
            ),
            ollama_model=(os.getenv("OLLAMA_MODEL", "qwen2.5:3b").strip() or "qwen2.5:3b"),
        )
