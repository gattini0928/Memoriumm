import { useEffect, useState, useRef } from "react";
import { useAuth } from "../contexts/AuthContext";

const API_URL = import.meta.env.VITE_API_URL;

async function fetchFollowStatus(token, logout, signal) {

    const response = await fetch(
        `${API_URL}/users/me/follow-status`,
        {
            headers: {
                Authorization: `Bearer ${token}`
            },
            signal
        }
    );

    if (signal?.aborted) return null;

    if (response.status === 401) {
        logout();
        return null;
    }

    if (!response.ok) {
        throw new Error("Não foi possível carregar as conexões.");
    }

    return response.json();
}

export function useFollowStatus() {

    const { user, token, logout, updateUser } = useAuth();

    const [followStatus, setFollowStatus] = useState(null);
    const [changingID, setChangingID] = useState(null);
    const [followError, setFollowError] = useState("");

    const changing = useRef(false);

    useEffect(() => {

        if (!token) return;

        const controller = new AbortController();

        async function loadStatus() {

            try {
                const data = await fetchFollowStatus(
                    token,
                    logout,
                    controller.signal
                );

                if (data && !controller.signal.aborted) {
                    setFollowStatus(data);
                }

            } catch {
                if (!controller.signal.aborted) {
                    setFollowError(
                        "Não foi possível carregar as conexões."
                    );
                }
            }
        }

        loadStatus();

        return () => controller.abort();

    }, [token, logout]);

    function getStatus(userID) {

        if (!followStatus) return null;

        if (followStatus.following.includes(userID)) {
            return "following";
        }

        if (followStatus.requested.includes(userID)) {
            return "requested";
        }

        return "none";
    }

    async function toggleFollow(userID) {

        if (
            !followStatus ||
            changing.current ||
            userID === user.uuid
        ) return;

        changing.current = true;

        setChangingID(userID);
        setFollowError("");

        const status = getStatus(userID);

        const action = status === "none"
            ? "follow"
            : "unfollow";

        let changed = false;

        try {
            const response = await fetch(
                `${API_URL}/users/${userID}/${action}`,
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

            if (!response.ok) {
                throw new Error();
            }

            changed = true;

            const data = await fetchFollowStatus(token, logout);

            if (!data) return;

            setFollowStatus(data);

            updateUser(previous =>
                previous?.uuid === user.uuid
                    ? {
                        ...previous,
                        followingCount: data.following.length
                    }
                    : previous
            );

        } catch {

            if (changed) {
                setFollowStatus(null);

                setFollowError(
                    "Conexão alterada, mas não foi possível atualizar a lista. Reabra o modal."
                );
            } else {
                setFollowError(
                    "Não foi possível alterar a conexão."
                );
            }

        } finally {
            changing.current = false;
            setChangingID(null);
        }
    }

    return {
        followStatus,
        getStatus,
        toggleFollow,
        changingID,
        followError
    };
}