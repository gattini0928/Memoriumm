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
import { useAuth } from "../contexts/AuthContext";

import UpdateMemoryModal from "./UpdateMemoryModal";
import DeleteMemoryModal from "./DeleteMemoryModal";
import LazyImage from "./LazyImage";

const API_URL = import.meta.env.VITE_API_URL;

function MemoryCard({
    memory,
    author,
    onUpdated,
    onDeleted
}) {

    const { user, token, logout } = useAuth();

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

    return (
        <article className="memory-card">

            {memory.pinned && (
                <div className="memory-pinned">
                    <Pin size={14} />
                    Memória fixada
                </div>
            )}

            <header className="memory-header">

                <div className="memory-avatar">
                    {author.profilePicture ? (
                        <img
                            src={author.profilePicture}
                            alt="Foto de perfil"
                        />
                    ) : (
                        <UserRound size={24} />
                    )}
                </div>

                <div className="memory-author">
                    <strong>{author.name}</strong>
                    <span>@{author.username}</span>
                </div>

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

                <span className={memory.liked ? "active" : ""}>
                    <Heart size={19} />
                    {memory.likesCount}
                </span>

                <span className={memory.autumnHyped ? "active" : ""}>
                    <Leaf size={19} />
                    {memory.autumnHypesCount}
                </span>

                <span>
                    <MessageCircle size={19} />
                    {memory.commentsCount}
                </span>

                <span className={memory.favorited ? "active" : ""}>
                    <Bookmark size={19} />
                </span>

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

        </article>
    );
}

export default MemoryCard;