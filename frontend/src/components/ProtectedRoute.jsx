import { Navigate, Outlet, useLocation } from "react-router-dom";
import { useAuth } from "../contexts/AuthContext";

function ProtectedRoute() {

    const location = useLocation();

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
        : (
            <Navigate
                to="/login"
                replace
                state={{
                    from: {
                        pathname: location.pathname,
                        search: location.search,
                        hash: location.hash
                    }
                }}
            />
        );
}

export default ProtectedRoute;
