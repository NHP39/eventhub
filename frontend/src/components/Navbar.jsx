import { Link, useLocation, useNavigate } from 'react-router-dom';
import { useState, useEffect, useRef } from 'react';
import { useAuth } from '../contexts/AuthContext';
import { eventApi } from '../services/api';
import { HiOutlineTicket, HiOutlineSearch, HiTrendingUp, HiOutlinePlusCircle, HiMenu, HiX } from 'react-icons/hi';

export default function Navbar() {
  const { user, logout, isAdmin, isManager } = useAuth();
  const location = useLocation();
  const navigate = useNavigate();
  const isActive = (path) => location.pathname === path ? 'active' : '';
  const [showDrop, setShowDrop] = useState(false);
  const [showMenu, setShowMenu] = useState(false);
  const [keyword, setKeyword] = useState('');
  const [suggestions, setSuggestions] = useState([]);
  const [showSuggestions, setShowSuggestions] = useState(false);
  const ref = useRef(null);
  const searchRef = useRef(null);
  const navRef = useRef(null);
  const menuButton = useRef(null);

  useEffect(() => {
    function onClickOutside(e) {
      if (ref.current && !ref.current.contains(e.target)) setShowDrop(false);
      if (searchRef.current && !searchRef.current.contains(e.target)) setShowSuggestions(false);
      if (navRef.current && !navRef.current.contains(e.target)) setShowMenu(false);
    }
    document.addEventListener('pointerdown', onClickOutside);
    return () => document.removeEventListener('pointerdown', onClickOutside);
  }, []);

  function closeNavigation() {
    setShowMenu(false);
    setShowDrop(false);
    setShowSuggestions(false);
  }

  function handleEscape(event) {
    if (event.key !== 'Escape') return;
    if (showDrop) {
      setShowDrop(false);
      ref.current?.querySelector('button')?.focus();
    } else if (showSuggestions) {
      setShowSuggestions(false);
    } else if (showMenu) {
      setShowMenu(false);
      menuButton.current?.focus();
    }
  }

  useEffect(() => {
    if (showSuggestions && suggestions.length === 0) {
      eventApi.getSearchSuggestions().then(res => setSuggestions(res.data)).catch(() => {});
    }
  }, [showSuggestions, suggestions.length]);

  const handleSearch = (e) => {
    e.preventDefault();
    closeNavigation();
    if (keyword.trim()) {
      navigate(`/events?keyword=${encodeURIComponent(keyword)}`);
    } else {
      navigate(`/events`);
    }
  };

  const handleSuggestionClick = (suggestion) => {
    setKeyword(suggestion);
    closeNavigation();
    navigate(`/events?keyword=${encodeURIComponent(suggestion)}`);
  };

  const handleCreateEventClick = () => {
    closeNavigation();
    if (!user) {
      navigate('/login');
    } else if (isAdmin || isManager) {
      navigate('/admin/events');
    } else {
      navigate('/register-organizer');
    }
  };

  return (
    <nav className="navbar" ref={navRef} onKeyDown={handleEscape} aria-label="Điều hướng chính">
      <div className="navbar-inner">
        <Link to="/" className="navbar-logo" onClick={closeNavigation}>
          <HiOutlineTicket size={28} />
          <span>EventHub</span>
        </Link>

        <button type="button" className="navbar-toggle btn btn-outline" ref={menuButton}
          aria-label={showMenu ? 'Đóng menu' : 'Mở menu'} aria-expanded={showMenu} aria-controls="main-navigation"
          onClick={() => {
            setShowMenu(!showMenu);
            setShowDrop(false);
            setShowSuggestions(false);
          }}>
          {showMenu ? <HiX size={24} /> : <HiMenu size={24} />}
        </button>

        <div className="navbar-search" ref={searchRef}>
          <form className="navbar-search-form" onSubmit={handleSearch} role="search">
            <button type="submit" aria-label="Tìm sự kiện"><HiOutlineSearch size={20} /></button>
            <input 
              type="search"
              aria-label="Từ khóa tìm sự kiện"
              placeholder="Bạn muốn tìm sự kiện gì?" 
              value={keyword}
              onChange={(e) => setKeyword(e.target.value)}
              onFocus={() => {
                setShowMenu(false);
                setShowDrop(false);
                setShowSuggestions(true);
              }}
            />
          </form>

          {/* Hot Suggestions Dropdown */}
          {showSuggestions && suggestions.length > 0 && !keyword && (
            <div className="search-suggestions" style={{ position: 'absolute', top: '100%', left: 0, right: 0, background: 'var(--bg-lighter)', borderRadius: '12px', marginTop: '8px', padding: '12px', boxShadow: '0 8px 24px rgba(0,0,0,0.3)', border: '1px solid var(--border)', zIndex: 101 }}>
              <h4 style={{ fontSize: '0.85rem', color: 'var(--text-muted)', marginBottom: '12px', display: 'flex', alignItems: 'center', gap: '6px' }}>
                <HiTrendingUp /> Gợi ý nổi bật
              </h4>
              <ul style={{ listStyle: 'none', margin: 0, padding: 0 }}>
                {suggestions.map((sug, idx) => (
                  <li key={idx}>
                    <button type="button" className="navbar-suggestion" onClick={() => handleSuggestionClick(sug)}>
                      <HiOutlineSearch size={14} /> {sug}
                    </button>
                  </li>
                ))}
              </ul>
            </div>
          )}
        </div>

        <div id="main-navigation" className={`navbar-menu${showMenu ? ' is-open' : ''}`}>
        <div className="navbar-links">
          <Link to="/" className={isActive('/')} onClick={closeNavigation}>Trang chủ</Link>
          <Link to="/events" className={isActive('/events')} onClick={closeNavigation}>Sự kiện</Link>
          {user && <Link to="/favorites" className={isActive('/favorites')} onClick={closeNavigation}>Yêu thích</Link>}
          {user && <Link to="/bookings" className={isActive('/bookings')} onClick={closeNavigation}>Vé của tôi</Link>}
          {(isAdmin || isManager) && <Link to="/admin" className={isActive('/admin')} onClick={closeNavigation}>Quản trị</Link>}
          
          {/* Create Event CTA */}
          <button
            onClick={handleCreateEventClick}
            style={{ 
              display: 'flex', alignItems: 'center', gap: 6,
              background: 'var(--primary)', 
              color: '#fff', border: 'none', borderRadius: '20px', 
              padding: '6px 16px', cursor: 'pointer', fontWeight: 600, 
              fontSize: '0.85rem', whiteSpace: 'nowrap',
              transition: 'all 0.2s ease',
              boxShadow: '0 2px 8px rgba(124, 58, 237, 0.3)',
            }}
            onMouseOver={e => e.currentTarget.style.transform = 'translateY(-1px)'}
            onMouseOut={e => e.currentTarget.style.transform = 'translateY(0)'}
          >
            <HiOutlinePlusCircle size={16} />
            Tạo sự kiện
          </button>
        </div>

        <div className="navbar-actions">
          {user ? (
            <div className="navbar-account" ref={ref}>
              <button type="button" className="navbar-user" aria-expanded={showDrop} aria-controls="account-navigation"
                onClick={() => { setShowDrop(!showDrop); setShowSuggestions(false); }}>
                <span className="navbar-avatar">{user.fullName?.charAt(0)}</span>
                <span className="navbar-user-name">{user.fullName}</span>
              </button>
              
              {showDrop && (
                <div className="user-dropdown slide-up" id="account-navigation">
                  <div className="dropdown-info">
                    <strong>{user.fullName}</strong>
                    <small>{user.email}</small>
                    <small style={{ color: isAdmin ? '#e74c3c' : isManager ? '#3498db' : 'var(--text-muted)', fontWeight: 600, textTransform: 'uppercase', fontSize: '0.7rem', letterSpacing: '0.5px' }}>
                      {isAdmin ? '⚙️ Admin' : isManager ? '🏢 Ban tổ chức' : '👤 Người dùng'}
                    </small>
                  </div>
                  <Link to="/profile" className="dropdown-item" onClick={closeNavigation}>👤 Hồ sơ cá nhân</Link>
                  <Link to="/favorites" className="dropdown-item" onClick={closeNavigation}>♥ Sự kiện yêu thích</Link>
                  <Link to="/bookings" className="dropdown-item" onClick={closeNavigation}>🎫 Vé của tôi</Link>
                  {(isAdmin || isManager) && <Link to="/admin" className="dropdown-item" onClick={closeNavigation}>⚙️ Bảng điều khiển</Link>}
                  <button onClick={() => { closeNavigation(); logout(); }} className="dropdown-item text-danger">Đăng xuất</button>
                </div>
              )}
            </div>
          ) : (
            <>
              <Link to="/login" className="btn btn-outline btn-sm" onClick={closeNavigation}>Đăng nhập</Link>
              <Link to="/register" className="btn btn-primary btn-sm" onClick={closeNavigation}>Đăng ký</Link>
            </>
          )}
        </div>
        </div>
      </div>
    </nav>
  );
}
