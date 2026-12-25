import {
    useState,
    useEffect,
    useCallback,
    useRef
} from "react";

import { useAuth } from "../contexts/AuthContext";

const API_URL = import.meta.env.VITE_API_URL;

export function useFollowRequests() {

    const { user, token, logout, updateUser } = useAuth();

    const [requests, setRequests] = useState([]);
    const [loading, setLoading] = useState(true);
    const [processingID, setProcessingID] = useState(null);
    const [error, setError] = useState("");

    const controllerRef = useRef(null);
    const processing = useRef(false);

    const loadRequests = useCallback(async () => {

        if (!token || processing.current) return;

        controllerRef.current?.abort();

        const controller = new AbortController();

        controllerRef.current = controller;

        try {
            const response = await fetch(
                `${API_URL}/users/me/follow-requests`,
                {
                    headers: {
                        Authorization: `Bearer ${token}`
                    },
                    signal: controller.signal
                }
            );

            if (controller.signal.aborted) return;

            if (response.status === 401) {
                logout();
                return;
            }

            if (!response.ok) {
                throw new Error();
            }

            const data = await response.json();

            if (!controller.signal.aborted) {
                setRequests(data);
                setError("");
            }

        } catch {
            if (!controller.signal.aborted) {
                setError(
                    "Não foi possível carregar as solicitações."
                );
            }
        } finally {
            if (!controller.signal.aborted) {
                setLoading(false);
            }
        }

    }, [token, logout]);

    useEffect(() => {

        if (!token) return;

        const timeout = setTimeout(() => {
            loadRequests();
        }, 0);

        const interval = setInterval(() => {
            if (!document.hidden) {
                loadRequests();
            }
        }, 30000);

        window.addEventListener("focus", loadRequests);

        return () => {
            clearTimeout(timeout);
            clearInterval(interval);
            controllerRef.current?.abort();
            window.removeEventListener("focus", loadRequests);
        };

    }, [token, loadRequests]);

    async function respondToRequest(requestID, action) {

        if (processing.current) return;

        processing.current = true;
        controllerRef.current?.abort();

        setProcessingID(requestID);
        setError("");

        let completed = false;

        try {
            const response = await fetch(
                `${API_URL}/users/me/follow-requests/${requestID}/${action}`,
                {
                    method: "POST",
                    headers: {
                        Authorization: `Bearer ${token}`
                    }
                }
            );

            if (response.status === 401) {
                logout();
                return;
            }

            if (response.status === 404) {
                setRequests(previous =>
                    previous.filter(
                        request => request.uuid !== requestID
                    )
                );

                setError("Esta solicitação não está mais disponível.");
                return;
            }

            if (!response.ok) {
                throw new Error();
            }

            completed = true;

            setRequests(previous =>
                previous.filter(
                    request => request.uuid !== requestID
                )
            );

            if (action === "accept") {

                const profileResponse = await fetch(
                    `${API_URL}/users/me`,
                    {
                        headers: {
                            Authorization: `Bearer ${token}`
                        }
                    }
                );

                if (profileResponse.status === 401) {
                    logout();
                    return;
                }

                if (!profileResponse.ok) {
                    throw new Error();
                }

                const data = await profileResponse.json();

                updateUser(previous =>
                    previous?.uuid === user.uuid
                        ? {
                            ...previous,
                            followersCount: data.followersCount
                        }
                        : previous
                );
            }

        } catch {
            setError(
                completed
                    ? "Solicitação aceita, mas não foi possível atualizar o perfil."
                    : "Não foi possível responder à solicitação."
            );
        } finally {
            processing.current = false;
            setProcessingID(null);
        }
    }

    return {
        requests,
        loading,
        error,
        processingID,
        loadRequests,
        respondToRequest
    };
}