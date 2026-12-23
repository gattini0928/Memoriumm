import { Navigate, Outlet } from "react-router-dom";
import { useAuth } from "../contexts/AuthContext";

function ProtectedRoute() {

    const {
        isAuthenticated,
        loading,
        error,
        refreshUser,
        logout
    } = useAuth();

    if (loading) {
        return <p>Carregando...</p>;
    }

    if (error) {
        return (
            <main>
                <p role="alert">{error}</p>

                <button onClick={refreshUser}>
                    Tentar novamente
                </button>

                <button onClick={logout}>
                    Sair
                </button>
            </main>
        );
    }

    return isAuthenticated
        ? <Outlet />
        : <Navigate to="/login" replace />;
}

export default ProtectedRoute;