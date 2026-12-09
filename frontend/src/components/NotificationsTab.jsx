import { useCallback, useEffect, useState } from 'react';
import { Bell, Check, ChevronLeft, ChevronRight, RefreshCw } from 'lucide-react';
import { api } from '../api/client';

const TYPE_META = {
  BOOK_BORROWED: { label: 'Ödünç Alındı', cls: 'badge-indigo' },
  BOOK_RETURNED: { label: 'İade Edildi', cls: 'badge-emerald' },
  BOOK_OVERDUE: { label: 'Gecikme Uyarısı', cls: 'badge-rose' },
  BOOK_AVAILABLE: { label: 'Kitap Müsait', cls: 'badge-amber' },
};

export default function NotificationsTab({ auth, notify, onDataChanged }) {
  const [items, setItems] = useState([]);
  const [loading, setLoading] = useState(false);
  const [unreadOnly, setUnreadOnly] = useState(false);
  const [page, setPage] = useState(0);
  const [totalCount, setTotalCount] = useState(0);
  const [totalPages, setTotalPages] = useState(1);
  const [busyId, setBusyId] = useState(null);

  const isStaff = auth && (auth.role === 'ADMIN' || auth.role === 'LIBRARIAN');

  const loadNotifications = useCallback(async () => {
    if (!auth) return;
    setLoading(true);
    try {
      const res = await api.getNotifications({
        memberId: isStaff ? '' : auth.memberId,
        unreadOnly,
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
  }, [auth, isStaff, notify, page, unreadOnly]);

  useEffect(() => {
    loadNotifications();
  }, [loadNotifications]);

  const handleMarkRead = async (item) => {
    setBusyId(item.id);
    try {
      const res = await api.markNotificationRead(item.id);
      notify('Bildirim okundu olarak işaretlendi.', 'success', res.correlationId);
      loadNotifications();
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
          <Bell size={32} />
          <h4>Bildirimler için giriş yapın</h4>
          <p>RabbitMQ üzerinden asenkron üretilen bildirimleri görmek için oturum açın.</p>
        </div>
      </div>
    );
  }

  return (
    <div className="card">
      <div className="card-header">
        <div>
          <h3>
            <Bell size={17} /> Bildirimler (RabbitMQ Event-Driven)
          </h3>
          <p>
            {isStaff
              ? 'Ödünç alma, iade ve gecikme olaylarından üretilen tüm bildirimler'
              : `Üye #${auth.memberId} için oluşturulan bildirimler`}
          </p>
        </div>

        <div className="toolbar">
          <select
            className="select"
            value={unreadOnly ? 'unread' : 'all'}
            onChange={(e) => {
              setPage(0);
              setUnreadOnly(e.target.value === 'unread');
            }}
          >
            <option value="all">Tüm Bildirimler</option>
            <option value="unread">Sadece Okunmamışlar</option>
          </select>

          <button className="btn btn-secondary" onClick={loadNotifications}>
            <RefreshCw size={15} /> Yenile
          </button>
        </div>
      </div>

      <div className="table-wrap">
        {loading ? (
          <div className="empty-state">Bildirimler yükleniyor...</div>
        ) : items.length === 0 ? (
          <div className="empty-state">
            <Bell size={30} />
            <h4>Henüz bildirim yok</h4>
            <p>Bir kitap ödünç alındığında veya iade edildiğinde RabbitMQ üzerinden otomatik düşer.</p>
          </div>
        ) : (
          <table>
            <thead>
              <tr>
                <th>Tür</th>
                <th>Mesaj</th>
                <th>Üye</th>
                <th>Tarih / Takip</th>
                <th>Durum</th>
                <th>İşlem</th>
              </tr>
            </thead>
            <tbody>
              {items.map((item) => {
                const meta = TYPE_META[item.type] || { label: item.type, cls: 'badge-slate' };
                return (
                  <tr key={item.id} style={item.read ? { opacity: 0.72 } : undefined}>
                    <td>
                      <span className={`badge ${meta.cls}`}>{meta.label}</span>
                    </td>
                    <td>
                      <strong>{item.bookTitle}</strong>
                      <div style={{ fontSize: 13, color: '#334155', marginTop: 2 }}>{item.message}</div>
                    </td>
                    <td>
                      <div>{item.recipientName || '—'}</div>
                      <div className="mono" style={{ color: '#64748b' }}>
                        Member #{item.memberId ?? '-'}
                      </div>
                    </td>
                    <td>
                      <div style={{ fontSize: 12.5 }}>
                        {item.createdAt ? item.createdAt.replace('T', ' ').slice(0, 16) : '—'}
                      </div>
                      {item.correlationId && (
                        <div className="mono" style={{ color: '#64748b' }}>
                          cid: {item.correlationId.slice(0, 8)}
                        </div>
                      )}
                    </td>
                    <td>
                      <span className={`badge ${item.read ? 'badge-slate' : 'badge-amber'}`}>
                        {item.read ? 'Okundu' : 'Yeni'}
                      </span>
                    </td>
                    <td>
                      {item.read ? (
                        <span style={{ color: '#94a3b8', fontSize: 12.5 }}>—</span>
                      ) : (
                        <button
                          className="btn btn-success btn-sm"
                          disabled={busyId === item.id}
                          onClick={() => handleMarkRead(item)}
                        >
                          <Check size={14} /> Okundu
                        </button>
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
