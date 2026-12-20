import { useCallback, useEffect, useState } from 'react';
import { BookOpen, RefreshCw, Send, Sparkles } from 'lucide-react';
import { api } from '../api/client';

const SAMPLE_QUESTIONS = [
  'İnsanları sürekli izleyen baskıcı bir devlet anlatan kitap var mı?',
  'Yalnızlık ve imkansız aşk temalı bir roman önerir misin?',
  'Yazılım mühendisliği ve temiz kod üzerine hangi kitap rafta var?',
];

export default function AiAssistantTab({ auth, notify }) {
  const [question, setQuestion] = useState('');
  const [asking, setAsking] = useState(false);
  const [syncing, setSyncing] = useState(false);
  const [statusInfo, setStatusInfo] = useState(null);
  const [result, setResult] = useState(null);

  const isStaff = auth && (auth.role === 'ADMIN' || auth.role === 'LIBRARIAN');

  const formatProviderName = (provider) => {
    if (provider === 'ollama') return 'Ollama';
    if (provider === 'auto') return 'Ollama → Yedek Gemini';
    return 'Gemini';
  };

  const statusProviderLabel = formatProviderName(statusInfo?.llmProvider);
  const statusModelSuffix = statusInfo?.llmModel ? ` (${statusInfo.llmModel})` : '';
  const answerProviderLabel = formatProviderName(result?.llmProvider || statusInfo?.llmProvider);
  const answerModelName = result?.llmModel || statusInfo?.llmModel;
  const answerModelSuffix = answerModelName ? ` (${answerModelName})` : '';

  const loadStatus = useCallback(async () => {
    try {
      const res = await api.aiStatus();
      setStatusInfo(res.data);
    } catch {
      setStatusInfo(null);
    }
  }, []);

  useEffect(() => {
    loadStatus();
  }, [loadStatus]);

  const submitQuestion = async (textToAsk) => {
    const trimmed = textToAsk.trim();
    if (trimmed.length < 2) {
      notify('Lütfen en az 2 karakterlik bir soru yazın.', 'error');
      return;
    }
    setAsking(true);
    try {
      const res = await api.aiAsk(trimmed, 3);
      setResult(res.data);
      loadStatus();
    } catch (err) {
      notify(err.message, 'error', err.correlationId);
    } finally {
      setAsking(false);
    }
  };

  const handleSubmit = (e) => {
    e.preventDefault();
    submitQuestion(question);
  };

  const handleSync = async () => {
    setSyncing(true);
    try {
      const res = await api.aiSync();
      notify(res.data?.message || 'Kitap indeksi güncellendi.', 'success', res.correlationId);
      loadStatus();
    } catch (err) {
      notify(err.message, 'error', err.correlationId);
    } finally {
      setSyncing(false);
    }
  };

  return (
    <div style={{ display: 'grid', gap: 20 }}>
      <div className="card">
        <div className="card-header">
          <div>
            <h3>
              <Sparkles size={17} /> AI Kütüphane Asistanı (RAG + pgvector)
            </h3>
            <p>
              Sorunuzu anlamsal olarak tarar, gerçek stok durumuna göre yanıtlar.
              {statusInfo && (
                <>
                  {' '}• İndeksli kitap: <strong>{statusInfo.indexedBooks}</strong>
                </>
              )}
            </p>
          </div>

          <div className="toolbar">
            {statusInfo && (
              <span className={`badge ${statusInfo.llmConfigured ? 'badge-emerald' : 'badge-indigo'}`}>
                {statusInfo.llmConfigured ? `${statusProviderLabel}${statusModelSuffix} + pgvector Aktif` : 'Anlamsal Arama Modu'}
              </span>
            )}
            {isStaff && (
              <button className="btn btn-secondary" onClick={handleSync} disabled={syncing}>
                <RefreshCw size={15} /> {syncing ? 'İndeksleniyor...' : 'İndeksi Güncelle'}
              </button>
            )}
          </div>
        </div>

        <form onSubmit={handleSubmit} className="toolbar" style={{ marginBottom: 14 }}>
          <input
            className="input"
            style={{ flex: 1, minWidth: 240 }}
            type="text"
            placeholder="Örn: Baskıcı bir devlet ve gözetim toplumu anlatan kitap öner..."
            value={question}
            onChange={(e) => setQuestion(e.target.value)}
            disabled={asking}
          />
          <button className="btn btn-primary" type="submit" disabled={asking}>
            <Send size={15} /> {asking ? 'Aranıyor...' : 'Sor'}
          </button>
        </form>

        <div style={{ display: 'flex', flexWrap: 'wrap', gap: 8 }}>
          {SAMPLE_QUESTIONS.map((sample) => (
            <button
              key={sample}
              type="button"
              className="ai-chip"
              disabled={asking}
              onClick={() => {
                setQuestion(sample);
                submitQuestion(sample);
              }}
            >
              {sample}
            </button>
          ))}
        </div>
      </div>

      {result && (
        <div className="card">
          <div className="card-header">
            <div>
              <h3>Asistan Yanıtı</h3>
              <p>
                {result.llmUsed
                  ? `pgvector sonuçları ${answerProviderLabel}${answerModelSuffix} ile yorumlandı`
                  : 'Anlamsal eşleşme özeti (LLM erişilemediğinde güvenli mod)'}
              </p>
            </div>
            {result.correlationId && (
              <span className="mono" style={{ color: '#64748b' }}>
                cid: {result.correlationId.slice(0, 8)}
              </span>
            )}
          </div>

          <div className="ai-answer-box">{result.answer}</div>

          {result.sources && result.sources.length > 0 && (
            <div style={{ marginTop: 18 }}>
              <h4 style={{ margin: '0 0 10px', fontSize: 14, color: '#334155' }}>
                Eşleşen Kaynak Kitaplar
              </h4>
              <div className="ai-source-grid">
                {result.sources.map((src) => (
                  <div key={src.bookId} className="ai-source-card">
                    <div style={{ display: 'flex', justifyContent: 'space-between', gap: 8 }}>
                      <strong>
                        <BookOpen size={14} style={{ verticalAlign: '-2px', marginRight: 5 }} />
                        {src.title}
                      </strong>
                      <span className="badge badge-indigo">%{Math.round((src.similarity || 0) * 100)}</span>
                    </div>
                    <div style={{ fontSize: 13, color: '#475569', marginTop: 4 }}>
                      {src.author} {src.category ? `• ${src.category}` : ''}{' '}
                      {src.publishYear ? `(${src.publishYear})` : ''}
                    </div>
                    <div style={{ marginTop: 10 }}>
                      <span className={`badge ${src.stock > 0 ? 'badge-emerald' : 'badge-rose'}`}>
                        {src.stock > 0 ? `Rafta ${src.stock} adet` : 'Stokta yok (Ödünçte)'}
                      </span>
                    </div>
                  </div>
                ))}
              </div>
            </div>
          )}
        </div>
      )}
    </div>
  );
}
