import { Courses, MySchedule, AcademyAdmin } from './pages/Academy';
import { useEffect } from 'react';
import { BrowserRouter as Router, Routes, Route, useNavigationType, useLocation } from 'react-router-dom';
import { Header, Footer } from './components';
import {
  HomePage,
  CartPage,
  ProductDetailPage,
  ProductsPage,
  ProfilePage,
  FavoritePage,
  LoginPage,
  RegisterPage,
  OrderHistoryPage,
  OrderDetailPage,
} from './pages';
import { ProtectedRoute } from './components/ProtectedRoute';
import { AdminDashboard, CategoryManagement, OrderManagement, ProductManagement, RevenueDashboard, UserManagement, VoucherManagement } from './pages';
import { CancellationManagement } from './pages/admin/CancellationManagement';
import './App.css';

function AppContent() {
  const location = useLocation();
  const navigation = useNavigationType();
  useEffect(() => {
    if (navigation !== 'POP' && !location.hash) window.scrollTo(0, 0);
  }, [navigation, location.pathname, location.search, location.hash]);

  const hideShell = ['/login', '/register'].includes(location.pathname);

  return (
    <div className="flex flex-col min-h-screen">
      {!hideShell && <Header />}
      <main className="min-w-0 flex-1">
        <Routes>
          <Route path="/" element={<HomePage />} />
          <Route path="/courses" element={<Courses />} />
          <Route path="/schedule" element={<ProtectedRoute><MySchedule key={location.key} /></ProtectedRoute>} />
          <Route path="/products" element={<ProductsPage key={location.search} />} />
          <Route path="/product/:slug" element={<ProductDetailPage />} />
          <Route path="/cart" element={<CartPage />} />
          <Route path="/profile" element={<ProfilePage />} />
          <Route path="/favorite" element={<FavoritePage />} />
          <Route path="/orders" element={<OrderHistoryPage />} />
          <Route path="/orders/:orderId" element={<OrderDetailPage />} />

          <Route
            path="/admin/*"
            element={
              <ProtectedRoute requiredRole="ADMIN">
                <AdminDashboard />
              </ProtectedRoute>
            }
          >
            <Route index element={<RevenueDashboard />} />
            <Route path="academy" element={<AcademyAdmin key={location.key} />} />
            <Route path="orders" element={<OrderManagement />} />
            <Route path="cancellations" element={<CancellationManagement />} />
            <Route path="products" element={<ProductManagement />} />
            <Route path="categories" element={<CategoryManagement />} />
            <Route path="users" element={<UserManagement />} />
            <Route path="vouchers" element={<VoucherManagement />} />
          </Route>

          <Route path="/login" element={<LoginPage />} />
          <Route path="/register" element={<RegisterPage />} />
        </Routes>
      </main>
      {!hideShell && <Footer />}
    </div>
  );
}

function App() {
  return (
    <Router>
      <AppContent />
    </Router>
  );
}

export default App;
