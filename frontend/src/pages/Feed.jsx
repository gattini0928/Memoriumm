import { useEffect, useState } from "react";
import { Leaf, RefreshCw } from "lucide-react";

import { useAuth } from "../contexts/AuthContext";
import MemoryCard from "../components/MemoryCard";
import logo from "../assets/memoriumm-desktop.svg";
import "../styles/feed.css";

const API_URL = import.meta.env.VITE_API_URL;

const TABS = [
    { id: "for-you", label: "Para você" },
    { id: "following", label: "Seguindo" }
];

function Feed() {
    const { user, token, logout } = useAuth();
    const [tab, setTab] = useState("for-you");

    return (
        <main className="feed-page">
            <img className="feed-logo" src={logo} alt="Memoriumm" />

            <section className="feed-container" aria-label="Feed de memórias">
                <header className="feed-header">
                    <h1>Feed</h1>

                    <div className="feed-tabs" role="group" aria-label="Tipo de feed">
                        {TABS.map(item => (
                            <button
                                key={item.id}
                                type="button"
                                className={tab === item.id ? "active" : ""}
                                aria-pressed={tab === item.id}
                                onClick={() => setTab(item.id)}
                            >
                                {item.label}
                            </button>
                        ))}
                    </div>
                </header>

                {user && token && (
                    <FeedMemories
                        key={`${user.uuid}:${tab}`}
                        tab={tab}
                        token={token}
                        logout={logout}
                    />
                )}
            </section>
        </main>
    );
}

function FeedMemories({ tab, token, logout }) {
    const [memories, setMemories] = useState([]);
    const [loading, setLoading] = useState(true);
    const [error, setError] = useState("");
    const [revision, setRevision] = useState(0);

    useEffect(() => {
        const controller = new AbortController();

        async function loadMemories() {
            try {
                const response = await fetch(`${API_URL}/memories/${tab}`, {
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
                    throw new Error("Não foi possível carregar as memórias.");
                }

                const data = await response.json();

                if (!Array.isArray(data)) {
                    throw new Error("Resposta inválida do servidor.");
                }

                if (!controller.signal.aborted) {
                    setMemories(data);
                }
            } catch {
                if (!controller.signal.aborted) {
                    setError("Não foi possível carregar o feed.");
                }
            } finally {
                if (!controller.signal.aborted) {
                    setLoading(false);
                }
            }
        }

        loadMemories();

        return () => controller.abort();
    }, [tab, token, logout, revision]);

    function updateMemory(memoryID, updatedMemory) {
        setMemories(previous => previous.map(memory => (
            memory.uuid === memoryID
                ? {
                    ...memory,
                    ...updatedMemory,
                    author: updatedMemory.author ?? memory.author
                }
                : memory
        )));
    }

    function removeMemory(memoryID) {
        setMemories(previous => previous.filter(memory => memory.uuid !== memoryID));
    }

    function retry() {
        setError("");
        setLoading(true);
        setRevision(previous => previous + 1);
    }

    const sortedMemories = [...memories].sort((first, second) => {
        const dateDifference = new Date(second.createdAt) - new Date(first.createdAt);
        return dateDifference || first.uuid.localeCompare(second.uuid);
    });

    if (loading) {
        return (
            <div className="feed-loading" role="status">
                <span className="feed-visually-hidden">Carregando memórias...</span>
                {[0, 1].map(index => (
                    <div className="feed-skeleton" key={index} aria-hidden="true">
                        <div className="feed-skeleton-header">
                            <div className="feed-skeleton-avatar" />
                            <div className="feed-skeleton-lines">
                                <div /><div />
                            </div>
                        </div>
                        <div className="feed-skeleton-title" />
                        <div className="feed-skeleton-description" />
                        <div className="feed-skeleton-image" />
                    </div>
                ))}
            </div>
        );
    }

    if (error) {
        return (
            <div className="feed-empty" role="alert">
                <Leaf size={36} aria-hidden="true" />
                <h2>{error}</h2>
                <button type="button" className="feed-retry" onClick={retry}>
                    <RefreshCw size={16} aria-hidden="true" />
                    Tentar novamente
                </button>
            </div>
        );
    }

    if (sortedMemories.length === 0) {
        return (
            <div className="feed-empty">
                <Leaf size={40} aria-hidden="true" />
                <h2>Nenhuma memória por aqui</h2>
                <p>
                    {tab === "following"
                        ? "As memórias das pessoas que você segue aparecerão aqui."
                        : "As memórias disponíveis para você aparecerão aqui."}
                </p>
            </div>
        );
    }

    return (
        <div className="feed-memories">
            {sortedMemories.map(memory => (
                <MemoryCard
                    key={memory.uuid}
                    memory={memory}
                    author={memory.author}
                    onUpdated={updated => updateMemory(memory.uuid, updated)}
                    onDeleted={() => removeMemory(memory.uuid)}
                />
            ))}
        </div>
    );
}

export default Feed;
