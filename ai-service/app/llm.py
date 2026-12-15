import logging
from typing import Protocol
import httpx

from app.repository import SimilarBookMatch

logger = logging.getLogger("ai-service.llm")


class LlmClient(Protocol):
    @property
    def is_configured(self) -> bool:
        ...

    async def generate_answer(self, question: str, sources: list[SimilarBookMatch]) -> tuple[str, bool]:
        ...


def build_grounded_prompt(question: str, sources: list[SimilarBookMatch]) -> str:
    """Halüsinasyonu önlemek için yalnızca gerçek kütüphane kayıtlarına dayalı prompt üretir."""
    lines = []
    for idx, book in enumerate(sources, start=1):
        stock_text = (
            f"Rafta {book.stock} adet mevcut"
            if book.stock > 0
            else "Stokta yok (şu an ödünçte, rezervasyon sırasına girilebilir)"
        )
        cat = book.category or "Genel"
        year = f" ({book.publish_year})" if book.publish_year else ""
        lines.append(
            f"{idx}) {book.title} | Yazar: {book.author} | Kategori: {cat}{year} | "
            f"Durum: {stock_text} | Benzerlik: {book.similarity:.2f}"
        )

    context = "\n".join(lines)
    return (
        "Sen bir kütüphane asistanısın. Cevabını SADECE aşağıdaki kütüphane kayıtlarına dayanarak "
        "kısa, net ve doğal Türkçe ile yaz.\n"
        "Kurallar:\n"
        "- Listede olmayan hiçbir kitap uydurma veya önerme.\n"
        "- Stok 0 ise mutlaka 'şu an ödünçte, rezervasyon yapabilirsiniz' bilgisini ver.\n"
        "- Kayıtlarda soruya uygun kitap yoksa açıkça belirt.\n\n"
        f"KÜTÜPHANE KAYITLARI:\n{context}\n\n"
        f"KULLANICI SORUSU:\n{question}"
    )


def build_fallback_answer(sources: list[SimilarBookMatch]) -> str:
    """Gemini API anahtarı yoksa veya kota/ağ hatası olursa çalışan güvenli Türkçe özet."""
    parts = []
    for book in sources:
        status = f"rafta {book.stock} adet var" if book.stock > 0 else "şu an ödünçte (rezervasyon yapabilirsiniz)"
        cat = f" [{book.category}]" if book.category else ""
        parts.append(f"• {book.title} ({book.author}){cat} — {status}")
    return "Sorunuza anlamsal olarak en yakın kitaplar:\n" + "\n".join(parts)


class GeminiLlmClient:
    """Google Gemini API üzerinden ücretsiz/kota korumalı RAG cevabı üretir."""

    def __init__(self, api_key: str, model: str = "gemini-2.5-flash", timeout_seconds: float = 15.0):
        self._api_key = api_key.strip()
        self._model = model
        self._timeout = timeout_seconds

    @property
    def is_configured(self) -> bool:
        return bool(self._api_key)

    async def generate_answer(self, question: str, sources: list[SimilarBookMatch]) -> tuple[str, bool]:
        if not self.is_configured:
            return build_fallback_answer(sources), False

        prompt = build_grounded_prompt(question, sources)
        url = f"https://generativelanguage.googleapis.com/v1beta/models/{self._model}:generateContent"
        payload = {
            "contents": [{"parts": [{"text": prompt}]}],
            "generationConfig": {"temperature": 0.2, "maxOutputTokens": 400},
        }
        headers = {
            "Content-Type": "application/json",
            "x-goog-api-key": self._api_key,
        }

        try:
            async with httpx.AsyncClient(timeout=self._timeout) as client:
                response = await client.post(url, json=payload, headers=headers)
            if response.status_code != 200:
                logger.warning("Gemini API %s döndü, özet cevaba geçiliyor.", response.status_code)
                return build_fallback_answer(sources), False

            data = response.json()
            candidates = data.get("candidates") or []
            if not candidates:
                return build_fallback_answer(sources), False
            parts = candidates[0].get("content", {}).get("parts") or []
            text = "".join(part.get("text", "") for part in parts).strip()
            if not text:
                return build_fallback_answer(sources), False
            return text, True
        except Exception as ex:
            logger.warning("Gemini API çağrısı başarısız (%s), özet cevaba geçiliyor.", ex)
            return build_fallback_answer(sources), False
