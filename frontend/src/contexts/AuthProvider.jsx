import { useEffect, useState, useCallback  } from "react";
import { AuthContext } from "./AuthContext";
import { jwtDecode } from "jwt-decode";

const API_URL = import.meta.env.VITE_API_URL;

export function AuthProvider({ children }) {

    const [token, setToken] = useState(
        () => sessionStorage.getItem("accessToken")
    );

    const [user, setUser] = useState(null);
    const [loading, setLoading] = useState(!!token);
    const [error, setError] = useState("");
    const [revision, setRevision] = useState(0);

    function login(accessToken) {
        sessionStorage.setItem("accessToken", accessToken);

        setUser(null);
        setLoading(true);
        setError("");
        setToken(accessToken);
        setRevision(previous => previous + 1);
    }

    const logout = useCallback(() => {
        sessionStorage.removeItem("accessToken");
        setToken(null);
        setUser(null);
        setError("");
        setLoading(false);
    }, []);

    useEffect(() => {
        if (!token) return;

        let remainingTime = 0;

        try {
            const { exp } = jwtDecode(token);

            if (Number.isFinite(exp)) {
                remainingTime = Math.max(0, exp * 1000 - Date.now());
            }

        } catch {
            remainingTime = 0;
        }

        const timeout = setTimeout(logout, remainingTime);

        return () => clearTimeout(timeout);

    }, [token, logout]);
    
    function refreshUser() {
        if (!token) return;

        setLoading(true);
        setError("");
        setRevision(previous => previous + 1);
    }

    useEffect(() => {

        if (!token) return;

        const controller = new AbortController();

        async function loadUser() {

            try {
                const response = await fetch(`${API_URL}/users/me`, {
                    method: "GET",
                    headers: {
                        Authorization: `Bearer ${token}`
                    },
                    signal: controller.signal
                });

                if (controller.signal.aborted) return;

                if (response.status === 401) {
                    logout();
                    return;
                }

                if (!response.ok) {
                    throw new Error("Não foi possível carregar o perfil.");
                }

                const data = await response.json();

                if (!controller.signal.aborted) {
                    setUser(data);
                }

            } catch {
                if (!controller.signal.aborted) {
                    setError("Não foi possível carregar o perfil.");
                }
            } finally {
                if (!controller.signal.aborted) {
                    setLoading(false);
                }
            }
        }

        loadUser();

        return () => controller.abort();

    }, [token, revision, logout]);

    return (
        <AuthContext.Provider value={{
            user,
            token,
            isAuthenticated: !!token && !!user,
            loading,
            error,
            login,
            logout,
            refreshUser,
            updateUser: setUser,
        }}>
            {children}
        </AuthContext.Provider>
    );
}
