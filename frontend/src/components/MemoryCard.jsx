import {
    UserRound,
    Pin,
    Heart,
    Leaf,
    MessageCircle,
    Bookmark,
    Ellipsis,
    Pencil,
    Trash2,
    PinOff
} from "lucide-react";
import "../styles/memoryCard.css";

import { useState, useEffect, useRef } from "react";
import { Link } from "react-router-dom";
import { useAuth } from "../contexts/AuthContext";

import UpdateMemoryModal from "./UpdateMemoryModal";
import DeleteMemoryModal from "./DeleteMemoryModal";
import LazyImage from "./LazyImage";
import CommentModal from "./CommentModal";

const API_URL = import.meta.env.VITE_API_URL;

function MemoryCard({
    memory,
    author,
    onUpdated,
    onDeleted
}) {

    const { user, token, logout } = useAuth();

    const [interacting, setInteracting] = useState(false);

    const [menuOpen, setMenuOpen] = useState(false);
    const [activeModal, setActiveModal] = useState(null);
    const [pinning, setPinning] = useState(false);
    const [error, setError] = useState("");

    const menuRef = useRef(null);

    const canManage =
        user?.uuid === author?.uuid &&
        typeof onUpdated === "function" &&
        typeof onDeleted === "function";

    useEffect(() => {

        if (!menuOpen) return;

        function handleOutsideClick(event) {
            if (!menuRef.current?.contains(event.target)) {
                setMenuOpen(false);
            }
        }

        function handleEscape(event) {
            if (event.key === "Escape") {
                setMenuOpen(false);
            }
        }

        document.addEventListener("pointerdown", handleOutsideClick);
        document.addEventListener("keydown", handleEscape);

        return () => {
            document.removeEventListener("pointerdown", handleOutsideClick);
            document.removeEventListener("keydown", handleEscape);
        };

    }, [menuOpen]);

    async function togglePin() {

        if (pinning) return;

        setMenuOpen(false);
        setPinning(true);
        setError("");

        const action = memory.pinned ? "unpin" : "pin";

        try {
            const response = await fetch(
                `${API_URL}/memories/${action}/${memory.uuid}`,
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

            const data = await response.json();

            onUpdated(data);

        } catch {
            setError("Não foi possível alterar a fixação da memória.");
        } finally {
            setPinning(false);
        }
    }

    async function toggleLike() {

        if (interacting) return;

        setInteracting(true);
        setError("");

        const action = memory.liked ? "unlike" : "like";

        try {
            const response = await fetch(
                `${API_URL}/memories/${action}/${memory.uuid}`,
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

            const data = await response.json();

            onUpdated({
                ...memory,
                liked: data.liked,
                likesCount: data.likesCount
            });

        } catch {
            setError("Não foi possível atualizar a curtida.");
        } finally {
            setInteracting(false);
        }
    }

    async function toggleAutumnHype() {

        if (interacting) return;

        setInteracting(true);
        setError("");

        const action = memory.autumnHyped ? "undo-hype" : "autumn-hype";

        try {
            const response = await fetch(
                `${API_URL}/memories/${action}/${memory.uuid}`,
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

            const data = await response.json();

            onUpdated({
                ...memory,
                autumnHyped: data.autumnHyped,
                autumnHypesCount: data.autumnHypesCount
            });

        } catch {
            setError("Não foi possível atualizar o hype.");
        } finally {
            setInteracting(false);
        }
    }

        async function toggleFavorite() {

        if (interacting) return;

        setInteracting(true);
        setError("");

        const action = memory.favorited ? "unfavorite" : "favorite";

        try {
            const response = await fetch(
                `${API_URL}/memories/${action}/${memory.uuid}`,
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

            const data = await response.json();

            onUpdated({
                ...memory,
                favorited: data.favorited,
            });

        } catch {
            setError("Não foi possível favoritar a memória.");
        } finally {
            setInteracting(false);
        }
    }

    return (
        <article className="memory-card">

            {memory.pinned && (
                <div className="memory-pinned">
                    <Pin size={14} />
                    Memória fixada
                </div>
            )}

            <header className="memory-header">

                <Link
                    className="memory-avatar"
                    to={`/profile/${author.uuid}`}
                    aria-label={`Perfil de ${author.name}`}
                >
                    {author.profilePicture ? (
                        <img
                            src={author.profilePicture}
                            alt="Foto de perfil"
                        />
                    ) : (
                        <UserRound size={24} />
                    )}
                </Link>

                <Link
                    className="memory-author"
                    to={`/profile/${author.uuid}`}
                >
                    <strong>{author.name}</strong>
                    <span>@{author.username}</span>
                </Link>

                <time className="memory-date">
                    {new Date(memory.createdAt)
                        .toLocaleDateString("pt-BR")}
                </time>
                {canManage && (
                    <div className="memory-menu" ref={menuRef}>

                        <button
                            type="button"
                            className="memory-menu-trigger"
                            aria-label="Gerenciar memória"
                            aria-expanded={menuOpen}
                            disabled={pinning}
                            onClick={() => setMenuOpen(previous => !previous)}
                        >
                            <Ellipsis size={22} />
                        </button>

                        {menuOpen && (
                            <div className="memory-menu-dropdown">

                                <button type="button" onClick={togglePin}>
                                    {memory.pinned
                                        ? <PinOff size={17} />
                                        : <Pin size={17} />}

                                    {memory.pinned
                                        ? "Desafixar memória"
                                        : "Fixar memória"}
                                </button>

                                <button
                                    type="button"
                                    onClick={() => {
                                        setMenuOpen(false);
                                        setActiveModal("update");
                                    }}
                                >
                                    <Pencil size={17} />
                                    Editar memória
                                </button>

                                <button
                                    type="button"
                                    className="memory-delete-option"
                                    onClick={() => {
                                        setMenuOpen(false);
                                        setActiveModal("delete");
                                    }}
                                >
                                    <Trash2 size={17} />
                                    Excluir memória
                                </button>

                            </div>
                        )}

                    </div>
                )}

            </header>

            {error && (
                <p className="message error" role="alert">
                    {error}
                </p>
            )}

            <div className="memory-content">

                <h3>{memory.title}</h3>

                <p>{memory.description}</p>

                {memory.photo && (
                    <LazyImage
                        className="memory-photo"
                        src={memory.photo}
                        alt={memory.title}
                    />
                )}

                <div className="memory-tags">
                    {memory.tags?.map(tag => (
                        <span key={tag.id}>
                            {tag.icon} {tag.name}
                        </span>
                    ))}
                </div>

            </div>

            <footer className="memory-actions">
                
                <button
                    type="button"
                    className={`memory-like ${memory.liked ? "active" : ""}`}
                    onClick={toggleLike}
                    disabled={interacting}
                    aria-pressed={memory.liked}
                >
                    <Heart
                        size={19}
                        fill={memory.liked ? "currentColor" : "none"}
                    />
                    {memory.likesCount}
                </button>

                <button 
                    type="button"
                    className={`memory-hype ${memory.autumnHyped ? "active" : ""}`}
                    onClick={toggleAutumnHype}
                    disabled={interacting}
                    aria-pressed={memory.autumnHyped}
                    >
                    <Leaf size={19} 
                        fill={memory.autumnHyped ? "currentColor" : "none"}
                    />
                    {memory.autumnHypesCount}
                </button>

                <button
                    type="button"
                    className="memory-comment"
                    onClick={() => setActiveModal("comments")}
                    aria-label="Ver comentários"
                    aria-haspopup="dialog"
                >
                    <MessageCircle size={19} />
                    {memory.commentsCount}
                </button>

                <button 
                    type="button"
                    className={`memory-favorite ${memory.favorited ? "active" : ""}`}
                    onClick={toggleFavorite}
                    disabled={interacting}
                    aria-pressed={memory.favorited}>
                    <Bookmark size={19}
                    fill={memory.favorited ? "currentColor" : "none"} 
                    />
                </button>

            </footer>

            {activeModal === "update" && (
                <UpdateMemoryModal
                    memory={memory}
                    onUpdated={onUpdated}
                    onClose={() => setActiveModal(null)}
                />
            )}

            {activeModal === "delete" && (
                <DeleteMemoryModal
                    memory={memory}
                    onDeleted={onDeleted}
                    onClose={() => setActiveModal(null)}
                />
            )}

            {activeModal === "comments" && (
                <CommentModal
                    memory={memory}
                    author={author}
                    onClose={() => setActiveModal(null)}
                    onCountChanged={count =>
                        onUpdated({
                            ...memory,
                            commentsCount: count
                        })
                    }
                />
            )}

        </article>
    );
}

export default MemoryCard;