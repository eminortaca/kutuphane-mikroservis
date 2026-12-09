import { useCallback, useEffect, useState } from 'react';
import { ChevronLeft, ChevronRight, Clock, RefreshCw, XCircle } from 'lucide-react';
import { api } from '../api/client';

const STATUS_META = {
  WAITING: { label: 'Sırada Bekliyor', cls: 'badge-indigo' },
  NOTIFIED: { label: 'Müsait • Bildirildi', cls: 'badge-amber' },
  FULFILLED: { label: 'Ödünç Alındı', cls: 'badge-emerald' },
  CANCELLED: { label: 'İptal Edildi', cls: 'badge-slate' },
  EXPIRED: { label: 'Süresi Doldu', cls: 'badge-rose' },
};

export default function ReservationsTab({ auth, members, notify, onDataChanged }) {
  const [items, setItems] = useState([]);
  const [loading, setLoading] = useState(false);
  const [statusFilter, setStatusFilter] = useState('');
  const [memberFilter, setMemberFilter] = useState('');
  const [page, setPage] = useState(0);
  const [totalCount, setTotalCount] = useState(0);
  const [totalPages, setTotalPages] = useState(1);
  const [busyId, setBusyId] = useState(null);

  const isStaff = auth && (auth.role === 'ADMIN' || auth.role === 'LIBRARIAN');

  const loadReservations = useCallback(async () => {
    if (!auth) return;
    setLoading(true);
    try {
      const res = await api.getReservations({
        status: statusFilter,
        memberId: isStaff ? memberFilter : auth.memberId,
        page,
        size: 10,
      });
      setItems(res.items || []);
      setTotalCount(res.totalCount);
      setTotalPages(res.totalPages);
    } catch (err) {
      notify(err.message, 'error', err.correlationId);
    } finally {
      setLoading(false);
    }
  }, [auth, isStaff, memberFilter, notify, page, statusFilter]);

  useEffect(() => {
    loadReservations();
  }, [loadReservations]);

  const handleCancel = async (item) => {
    setBusyId(item.id);
    try {
      const res = await api.cancelReservation(item.id);
      notify(`"${item.bookTitle}" rezervasyonu iptal edildi.`, 'success', res.correlationId);
      loadReservations();
      onDataChanged();
    } catch (err) {
      notify(err.message, 'error', err.correlationId);
    } finally {
      setBusyId(null);
    }
  };

  if (!auth) {
    return (
      <div className="card">
        <div className="empty-state">
          <Clock size={32} />
          <h4>Rezervasyonlar için giriş yapın</h4>
          <p>Stokta olmayan kitaplar için sıraya girebilir ve mevcut rezervasyonlarınızı takip edebilirsiniz.</p>
        </div>
      </div>
    );
  }

  return (
    <div className="card">
      <div className="card-header">
        <div>
          <h3>
            <Clock size={17} /> Kitap Rezervasyonları
          </h3>
          <p>
            Stokta olmayan kitaplar için bekleme sırası (FIFO) • İade edilince ilk sıradaki üyeye otomatik
            bildirim gider
          </p>
        </div>

        <div className="toolbar">
          <select
            className="select"
            value={statusFilter}
            onChange={(e) => {
              setPage(0);
              setStatusFilter(e.target.value);
            }}
          >
            <option value="">Tüm Durumlar</option>
            <option value="WAITING">Sırada Bekliyor (WAITING)</option>
            <option value="NOTIFIED">Bildirildi (NOTIFIED)</option>
            <option value="FULFILLED">Tamamlandı (FULFILLED)</option>
            <option value="CANCELLED">İptal Edildi (CANCELLED)</option>
            <option value="EXPIRED">Süresi Doldu (EXPIRED)</option>
          </select>

          {isStaff && (
            <select
              className="select"
              value={memberFilter}
              onChange={(e) => {
                setPage(0);
                setMemberFilter(e.target.value);
              }}
            >
              <option value="">Tüm Üyeler</option>
              {members.map((m) => (
                <option key={m.id} value={m.id}>
                  #{m.id} — {m.name}
                </option>
              ))}
            </select>
          )}

          <button className="btn btn-secondary" onClick={loadReservations}>
            <RefreshCw size={15} /> Yenile
          </button>
        </div>
      </div>

      <div className="table-wrap">
        {loading ? (
          <div className="empty-state">Rezervasyonlar yükleniyor...</div>
        ) : items.length === 0 ? (
          <div className="empty-state">
            <Clock size={30} />
            <h4>Henüz rezervasyon kaydı yok</h4>
            <p>Kitap Kataloğu sekmesinde stoğu 0 olan bir kitap için &quot;Rezerve Et&quot; butonunu kullanabilirsiniz.</p>
          </div>
        ) : (
          <table>
            <thead>
              <tr>
                <th>ID</th>
                <th>Kitap</th>
                <th>Üye</th>
                <th>Oluşturulma / Bildirim</th>
                <th>Durum</th>
                <th>İşlem</th>
              </tr>
            </thead>
            <tbody>
              {items.map((item) => {
                const meta = STATUS_META[item.status] || { label: item.status, cls: 'badge-slate' };
                const canCancel = item.status === 'WAITING' || item.status === 'NOTIFIED';
                return (
                  <tr key={item.id}>
                    <td className="mono">#{item.id}</td>
                    <td>
                      <strong>{item.bookTitle}</strong>
                      <div className="mono" style={{ color: '#64748b' }}>
                        Book #{item.bookId}
                      </div>
                    </td>
                    <td>
                      <strong>{item.memberName || '—'}</strong>
                      <div className="mono" style={{ color: '#64748b' }}>
                        Member #{item.memberId}
                      </div>
                    </td>
                    <td>
                      <div style={{ fontSize: 12.5 }}>
                        Sıraya giriş: {item.createdAt ? item.createdAt.replace('T', ' ').slice(0, 16) : '—'}
                      </div>
                      {item.notifiedAt && (
                        <div style={{ fontSize: 12.5, color: '#d97706', fontWeight: 600 }}>
                          Bildirildi: {item.notifiedAt.replace('T', ' ').slice(0, 16)}
                        </div>
                      )}
                      {item.expiresAt && (
                        <div style={{ fontSize: 12.5, color: '#64748b' }}>
                          Son alım: {item.expiresAt.replace('T', ' ').slice(0, 16)}
                        </div>
                      )}
                    </td>
                    <td>
                      <span className={`badge ${meta.cls}`}>{meta.label}</span>
                    </td>
                    <td>
                      {canCancel ? (
                        <button
                          className="btn btn-danger btn-sm"
                          disabled={busyId === item.id}
                          onClick={() => handleCancel(item)}
                        >
                          <XCircle size={14} /> İptal Et
                        </button>
                      ) : (
                        <span style={{ color: '#94a3b8', fontSize: 12.5 }}>—</span>
                      )}
                    </td>
                  </tr>
                );
              })}
            </tbody>
          </table>
        )}
      </div>

      <div className="pagination">
        <span>
          Sayfa {page + 1} / {totalPages} ({totalCount} kayıt)
        </span>
        <div className="toolbar">
          <button
            className="btn btn-secondary btn-sm"
            disabled={page <= 0}
            onClick={() => setPage((p) => p - 1)}
          >
            <ChevronLeft size={15} /> Önceki
          </button>
          <button
            className="btn btn-secondary btn-sm"
            disabled={page + 1 >= totalPages}
            onClick={() => setPage((p) => p + 1)}
          >
            Sonraki <ChevronRight size={15} />
          </button>
        </div>
      </div>
    </div>
  );
}
