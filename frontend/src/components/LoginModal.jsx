import { useState } from 'react';
import { Lock, LogIn, UserPlus, X } from 'lucide-react';
import { api } from '../api/client';

const DEMO_ACCOUNTS = [
  { username: 'admin', password: 'admin123', label: 'ADMIN', desc: 'Tüm yetkiler' },
  { username: 'librarian', password: 'lib123', label: 'LIBRARIAN', desc: 'Kitap, üye, ödünç' },
  { username: 'member1', password: 'member123', label: 'MEMBER #1', desc: 'Sadece kendi kayıtları' },
  { username: 'member2', password: 'member123', label: 'MEMBER #2', desc: 'IDOR testi için 2. üye' },
];

const EMPTY_REGISTER = {
  username: '',
  password: '',
  name: '',
  email: '',
  phone: '',
};

export default function LoginModal({ onClose, onSuccess, notify }) {
  const [mode, setMode] = useState('login');
  const [username, setUsername] = useState('admin');
  const [password, setPassword] = useState('admin123');
  const [registerForm, setRegisterForm] = useState(EMPTY_REGISTER);
  const [loading, setLoading] = useState(false);

  const handleLoginSubmit = async (e) => {
    e.preventDefault();
    setLoading(true);
    try {
      const res = await api.login(username, password);
      onSuccess(res.data);
      notify(`Hoş geldiniz, ${res.data.username} (${res.data.role})`, 'success', res.correlationId);
      onClose();
    } catch (err) {
      notify(err.message, 'error', err.correlationId);
    } finally {
      setLoading(false);
    }
  };

  const handleRegisterSubmit = async (e) => {
    e.preventDefault();
    setLoading(true);
    try {
      const res = await api.register(registerForm);
      onSuccess(res.data);
      notify(`Kayıt tamamlandı, hoş geldiniz ${res.data.username}!`, 'success', res.correlationId);
      onClose();
    } catch (err) {
      notify(err.message, 'error', err.correlationId);
    } finally {
      setLoading(false);
    }
  };

  return (
    <div className="modal-backdrop" onClick={onClose}>
      <div className="modal" onClick={(e) => e.stopPropagation()}>
        <div className="modal-header">
          <h3 style={{ display: 'flex', alignItems: 'center', gap: 8 }}>
            {mode === 'login' ? <Lock size={18} /> : <UserPlus size={18} />}
            {mode === 'login' ? 'JWT Giriş' : 'Yeni Üye Kaydı'}
          </h3>
          <button className="btn btn-secondary btn-sm" onClick={onClose} type="button">
            <X size={16} />
          </button>
        </div>

        <div style={{ display: 'flex', gap: 8, padding: '12px 20px 0' }}>
          <button
            type="button"
            className={`btn btn-sm ${mode === 'login' ? 'btn-primary' : 'btn-secondary'}`}
            onClick={() => setMode('login')}
          >
            <LogIn size={14} /> Giriş Yap
          </button>
          <button
            type="button"
            className={`btn btn-sm ${mode === 'register' ? 'btn-primary' : 'btn-secondary'}`}
            onClick={() => setMode('register')}
          >
            <UserPlus size={14} /> Kayıt Ol
          </button>
        </div>

        {mode === 'login' ? (
          <form onSubmit={handleLoginSubmit}>
            <div className="modal-body">
              <div>
                <div style={{ fontSize: 12, fontWeight: 700, color: '#64748b', marginBottom: 8 }}>
                  HIZLI DEMO HESAPLARI
                </div>
                <div className="demo-grid">
                  {DEMO_ACCOUNTS.map((acc) => (
                    <button
                      key={acc.username}
                      type="button"
                      className="demo-btn"
                      onClick={() => {
                        setUsername(acc.username);
                        setPassword(acc.password);
                      }}
                    >
                      <strong>
                        {acc.username} <span className="badge badge-indigo">{acc.label}</span>
                      </strong>
                      <span>{acc.desc}</span>
                    </button>
                  ))}
                </div>
              </div>

              <div className="field">
                <label>Kullanıcı Adı</label>
                <input
                  className="input"
                  value={username}
                  onChange={(e) => setUsername(e.target.value)}
                  required
                />
              </div>

              <div className="field">
                <label>Şifre</label>
                <input
                  className="input"
                  type="password"
                  value={password}
                  onChange={(e) => setPassword(e.target.value)}
                  required
                />
              </div>
            </div>

            <div className="modal-footer">
              <button type="button" className="btn btn-secondary" onClick={onClose}>
                Vazgeç
              </button>
              <button type="submit" className="btn btn-primary" disabled={loading}>
                <LogIn size={16} />
                {loading ? 'Giriş yapılıyor...' : 'Giriş Yap'}
              </button>
            </div>
          </form>
        ) : (
          <form onSubmit={handleRegisterSubmit}>
            <div className="modal-body">
              <div className="form-grid">
                <div className="field">
                  <label>Kullanıcı Adı *</label>
                  <input
                    className="input"
                    minLength={3}
                    maxLength={50}
                    required
                    value={registerForm.username}
                    onChange={(e) => setRegisterForm({ ...registerForm, username: e.target.value })}
                  />
                </div>
                <div className="field">
                  <label>Şifre (en az 6 karakter) *</label>
                  <input
                    className="input"
                    type="password"
                    minLength={6}
                    required
                    value={registerForm.password}
                    onChange={(e) => setRegisterForm({ ...registerForm, password: e.target.value })}
                  />
                </div>
              </div>

              <div className="field">
                <label>Ad Soyad *</label>
                <input
                  className="input"
                  required
                  value={registerForm.name}
                  onChange={(e) => setRegisterForm({ ...registerForm, name: e.target.value })}
                />
              </div>

              <div className="form-grid">
                <div className="field">
                  <label>E-posta *</label>
                  <input
                    className="input"
                    type="email"
                    required
                    value={registerForm.email}
                    onChange={(e) => setRegisterForm({ ...registerForm, email: e.target.value })}
                  />
                </div>
                <div className="field">
                  <label>Telefon *</label>
                  <input
                    className="input"
                    required
                    placeholder="0555 000 0000"
                    value={registerForm.phone}
                    onChange={(e) => setRegisterForm({ ...registerForm, phone: e.target.value })}
                  />
                </div>
              </div>
            </div>

            <div className="modal-footer">
              <button type="button" className="btn btn-secondary" onClick={onClose}>
                Vazgeç
              </button>
              <button type="submit" className="btn btn-primary" disabled={loading}>
                <UserPlus size={16} />
                {loading ? 'Kaydediliyor...' : 'Kayıt Ol ve Giriş Yap'}
              </button>
            </div>
          </form>
        )}
      </div>
    </div>
  );
}
