import { useEffect, useState } from "react";
import { useAuth } from "../contexts/AuthContext";

import {
    Images,
    Pin,
    Bookmark,
    ImageOff,
    Search,
    Tags,
    SlidersHorizontal,
    X
} from "lucide-react";

import MemoryDetailsModal from "../components/MemoryDetailsModal";
import "../styles/gallery.css";

const API_URL = import.meta.env.VITE_API_URL;

const TABS = [
    {
        id: "all",
        label: "Todas",
        icon: Images,
        endpoint: "/memories/me"
    },
    {
        id: "pinned",
        label: "Fixadas",
        icon: Pin,
        endpoint: "/memories/me/pinned"
    },
    {
        id: "favorites",
        label: "Favoritas",
        icon: Bookmark,
        endpoint: "/memories/me/favorites"
    }
];

function Gallery() {

    const [activeTab, setActiveTab] = useState("all");

    const currentTab = TABS.find(
        tab => tab.id === activeTab
    );

    return (

        <main className="gallery-page">

            <header className="gallery-heading">
                <Images size={30} />
                <h1>Minha galeria</h1>
            </header>

            <div className="gallery-tabs">

                {TABS.map(tab => {

                    const Icon = tab.icon;

                    return (

                        <button
                            type="button"
                            key={tab.id}
                            className={
                                activeTab === tab.id
                                    ? "active"
                                    : ""
                            }
                            aria-pressed={activeTab === tab.id}
                            onClick={() => setActiveTab(tab.id)}
                        >
                            <Icon size={20} />
                            {tab.label}
                        </button>

                    );
                })}

            </div>

            <GalleryCollection
                key={activeTab}
                tab={currentTab}
            />

        </main>
    );
}

function GalleryCollection({ tab }) {

    const { token, logout } = useAuth();

    const [memories, setMemories] = useState([]);
    const [selectedID, setSelectedID] = useState(null);

    const [loading, setLoading] = useState(true);
    const [error, setError] = useState("");

    const [search, setSearch] = useState("");
    const [sortBy, setSortBy] = useState("recent");
    const [visibility, setVisibility] = useState("all");
    const [selectedTagIds, setSelectedTagIds] = useState([]);

    useEffect(() => {

        const controller = new AbortController();

        async function loadMemories() {

            try {

                const response = await fetch(
                    `${API_URL}${tab.endpoint}`,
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
                    setMemories(data);
                }

            } catch {
                if (!controller.signal.aborted) {
                    setError(
                        "Não foi possível carregar as memórias."
                    );
                }
            } finally {
                if (!controller.signal.aborted) {
                    setLoading(false);
                }
            }
        }

        loadMemories();

        return () => controller.abort();

    }, [tab.endpoint, token, logout]);

    function handleMemoryUpdated(updatedMemory) {

        setMemories(previous =>
            previous
                .map(memory =>
                    memory.uuid === updatedMemory.uuid
                        ? { ...memory, ...updatedMemory }
                        : memory
                )
                .filter(memory => {

                    if (tab.id === "favorites") {
                        return memory.favorited;
                    }

                    if (tab.id === "pinned") {
                        return memory.pinned;
                    }

                    return true;
                })
        );

        if (
            (tab.id === "favorites" &&
                updatedMemory.favorited === false) ||
            (tab.id === "pinned" &&
                updatedMemory.pinned === false)
        ) {
            setSelectedID(null);
        }
    }

    function handleMemoryDeleted(memoryID) {

        setMemories(previous =>
            previous.filter(
                memory => memory.uuid !== memoryID
            )
        );

        setSelectedID(null);
    }

    const selectedMemory = memories.find(
        memory => memory.uuid === selectedID
    );

    const availableTags = [
        ...new Map(
            memories
                .flatMap(memory => memory.tags || [])
                .map(tag => [tag.id, tag])
        ).values()
    ].sort((a, b) => a.name.localeCompare(b.name, "pt-BR"));

    function normalizeSearch(value) {

        return (value || "")
            .normalize("NFD")
            .replace(/\p{M}/gu, "")
            .toLocaleLowerCase("pt-BR");
    }


    const filteredMemories = memories.filter(memory => {

    const query = normalizeSearch(search.trim());

    const matchesSearch =
        normalizeSearch(memory.title).includes(query) ||
        normalizeSearch(memory.description).includes(query) ||
        (memory.tags || []).some(tag =>
            normalizeSearch(tag.name).includes(query)
        );

    const matchesVisibility =
        visibility === "all" ||
        memory.visibility === visibility;

    const matchesTags = selectedTagIds.every(tagID =>
        (memory.tags || []).some(tag => tag.id === tagID)
    );

    return matchesSearch &&
           matchesVisibility &&
           matchesTags;
    });

    const orderedMemories = [...filteredMemories].sort((a, b) => {

        const recentFirst =
            new Date(b.createdAt) - new Date(a.createdAt);

        switch (sortBy) {

            case "old":
                return -recentFirst;

            case "likes":
                return b.likesCount - a.likesCount || recentFirst;

            case "hypes":
                return b.autumnHypesCount - a.autumnHypesCount || recentFirst;

            case "comments":
                return b.commentsCount - a.commentsCount || recentFirst;

            default:
                return recentFirst;
        }
    });

    const emptyMessages = {
        all: "Você ainda não publicou nenhuma memória.",
        pinned: "Você ainda não fixou nenhuma memória.",
        favorites: "Você ainda não favoritou nenhuma memória."
    };

    function toggleTag(tagID) {

        setSelectedTagIds(previous =>
            previous.includes(tagID)
                ? previous.filter(id => id !== tagID)
                : [...previous, tagID]
        );
    }

    function clearFilters() {

        setSearch("");
        setSortBy("recent");
        setVisibility("all");
        setSelectedTagIds([]);
    }

    return (

        <section className="gallery-collection">

            {!loading && !error && memories.length > 0 && (

                <div className="gallery-filters">

                    <div className="gallery-search">

                        <Search size={20} />

                        <input
                            type="search"
                            placeholder="Buscar memórias..."
                            aria-label="Buscar memórias"
                            value={search}
                            onChange={event => setSearch(event.target.value)}
                        />

                    </div>

                    <div className="gallery-filter-options">

                        <div className="gallery-filter-field">

                            <label htmlFor="gallery-sort">
                                <SlidersHorizontal size={15} />
                                Ordenar por
                            </label>

                            <select
                                id="gallery-sort"
                                value={sortBy}
                                onChange={event => setSortBy(event.target.value)}
                            >
                                <option value="recent">Mais recentes</option>
                                <option value="old">Mais antigas</option>
                                <option value="likes">Mais curtidas</option>
                                <option value="hypes">Mais hypadas</option>
                                <option value="comments">Mais comentadas</option>
                            </select>

                        </div>

                        <div className="gallery-filter-field">

                            <label htmlFor="gallery-visibility">
                                Visibilidade
                            </label>

                            <select
                                id="gallery-visibility"
                                value={visibility}
                                onChange={event =>
                                    setVisibility(event.target.value)
                                }
                            >
                                <option value="all">Todas</option>
                                <option value="PUBLIC">Públicas</option>
                                <option value="PRIVATE">Privadas</option>
                            </select>

                        </div>

                    </div>

                    <div className="gallery-filter-heading">

                        <span>
                            <Tags size={16} />
                            Filtrar por tags
                        </span>

                        <button
                            type="button"
                            className="gallery-clear-filters"
                            onClick={clearFilters}
                        >
                            <X size={14} />
                            Limpar filtros
                        </button>

                    </div>

                    {availableTags.length > 0 ? (

                        <div className="gallery-filter-tags">

                            {availableTags.map(tag => (

                                <button
                                    type="button"
                                    key={tag.id}
                                    className={
                                        selectedTagIds.includes(tag.id)
                                            ? "selected"
                                            : ""
                                    }
                                    aria-pressed={selectedTagIds.includes(tag.id)}
                                    onClick={() => toggleTag(tag.id)}
                                >
                                    {tag.icon} {tag.name}
                                </button>

                            ))}

                        </div>

                    ) : (

                        <span className="gallery-no-tags">
                            Nenhuma tag disponível.
                        </span>

                    )}

                </div>

            )}

            {loading ? (

                <div
                    className="gallery-grid"
                    aria-label="Carregando memórias"
                    aria-busy="true"
                >

                    {Array.from({ length: 6 }, (_, index) => (

                        <div
                            key={index}
                            className="gallery-skeleton"
                        />

                    ))}

                </div>

            ) : error ? (

                <p className="message error" role="alert">
                    {error}
                </p>

            ) : orderedMemories.length === 0 ? (

                <div className="gallery-empty">

                    <Images size={44} />

                    <h2>Nenhuma memória encontrada</h2>

                    <p>
                        {memories.length === 0
                            ? emptyMessages[tab.id]
                            : "Nenhuma memória corresponde aos filtros selecionados."}
                    </p>

                </div>

            ) : (
                <>
                    <p className="gallery-count">
                        {orderedMemories.length} de {memories.length} memórias
                    </p>
                    <div className="gallery-grid">

                        {orderedMemories.map(memory => (

                            <button
                                type="button"
                                className="gallery-item"
                                key={memory.uuid}
                                aria-label={`Abrir ${memory.title}`}
                                aria-haspopup="dialog"
                                onClick={() =>
                                    setSelectedID(memory.uuid)
                                }
                            >

                                <GalleryThumbnail
                                    key={memory.photo}
                                    src={memory.photo}
                                />

                                <div className="gallery-item-badges">

                                    {memory.pinned && (
                                        <span title="Fixada">
                                            <Pin size={16} />
                                        </span>
                                    )}

                                    {memory.favorited && (
                                        <span title="Favorita">
                                            <Bookmark
                                                size={16}
                                                fill="currentColor"
                                            />
                                        </span>
                                    )}

                                </div>

                                <div className="gallery-item-overlay">

                                    <strong>{memory.title}</strong>

                                    <span>
                                        {new Date(memory.createdAt)
                                            .toLocaleDateString("pt-BR")}
                                    </span>

                                </div>

                            </button>

                        ))}

                    </div>

                </>

            )}

            {selectedMemory && (

                <MemoryDetailsModal
                    key={selectedMemory.uuid}
                    memory={selectedMemory}
                    onUpdated={handleMemoryUpdated}
                    onDeleted={handleMemoryDeleted}
                    onClose={() => setSelectedID(null)}
                />

            )}

        </section>
    );
}

function GalleryThumbnail({ src }) {

    const [status, setStatus] = useState("loading");

    if (!src || status === "error") {

        return (
            <div className="gallery-image-fallback">
                <ImageOff size={32} />
            </div>
        );
    }

    return (

        <div className="gallery-thumbnail">

            {status === "loading" && (
                <div className="gallery-skeleton" />
            )}

            <img
                src={src}
                alt=""
                loading="lazy"
                decoding="async"
                className={status === "loaded" ? "loaded" : ""}
                onLoad={() => setStatus("loaded")}
                onError={() => setStatus("error")}
            />

        </div>
    );
}

export default Gallery;