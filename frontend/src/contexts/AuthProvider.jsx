import { useEffect, useState } from "react";
import { AuthContext } from "./AuthContext";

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

    function logout() {
        sessionStorage.removeItem("accessToken");

        setToken(null);
        setUser(null);
        setError("");
        setLoading(false);
    }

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
                    sessionStorage.removeItem("accessToken");
                    setToken(null);
                    setUser(null);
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

    }, [token, revision]);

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
