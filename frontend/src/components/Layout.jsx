import { Outlet } from 'react-router-dom';
import Navbar from './Navbar';
import Footer from './Footer';
import ChatWidget from './ChatWidget';
import { useAuth } from '../contexts/AuthContext';

export default function Layout() {
  const { user, loading } = useAuth();
  return (
    <>
      <Navbar />
      <main style={{ minHeight: 'calc(100vh - 70px)' }}>
        <Outlet />
      </main>
      <Footer />
      {!loading && <ChatWidget key={user?.id ?? 'guest'} />}
    </>
  );
}
