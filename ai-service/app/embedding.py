from threading import Lock
from typing import Protocol


class TextEmbedder(Protocol):
    model_name: str

    def embed_texts(self, texts: list[str]) -> list[list[float]]:
        ...

    def embed_query(self, text: str) -> list[float]:
        ...


def build_book_document(book: dict) -> str:
    """Kitap kaydını embedding modelinin anlam çıkarabileceği okunaklı bir metne dönüştürür."""
    title = (book.get("title") or "").strip()
    author = (book.get("author") or "").strip()
    category = (book.get("category") or "Genel").strip()
    publish_year = book.get("publishYear")
    year_text = f" ({publish_year})" if publish_year else ""
    return f"{title} - {author} - Kategori: {category}{year_text}"


class LocalSentenceTransformerEmbedder:
    """Türkçe destekli açık kaynak embedding modelini ilk istekte (lazy) yükler."""

    def __init__(self, model_name: str = "paraphrase-multilingual-MiniLM-L12-v2"):
        self.model_name = model_name
        self._model = None
        self._lock = Lock()

    def _get_model(self):
        if self._model is None:
            with self._lock:
                if self._model is None:
                    from sentence_transformers import SentenceTransformer

                    self._model = SentenceTransformer(self.model_name)
        return self._model

    def embed_texts(self, texts: list[str]) -> list[list[float]]:
        if not texts:
            return []
        vectors = self._get_model().encode(texts)
        return [vec.tolist() for vec in vectors]

    def embed_query(self, text: str) -> list[float]:
        return self.embed_texts([text])[0]
