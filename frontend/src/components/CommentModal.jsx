import { useEffect, useState } from "react";
import { Link } from "react-router-dom";
import { useAuth } from "../contexts/AuthContext";

import {
    UserRound,
    MessageCircle,
    Send,
    Pencil,
    Trash2,
    Save,
    X
} from "lucide-react";

import MemoryDialog from "./MemoryDialog";
import "../styles/commentModal.css";

const API_URL = import.meta.env.VITE_API_URL;

function CommentModal({ memory, author, onClose, onCountChanged }) {

    const { user, token, logout } = useAuth();

    const [comments, setComments] = useState([]);
    const [text, setText] = useState("");
    const [editingID, setEditingID] = useState(null);
    const [deleteID, setDeleteID] = useState(null);

    const [loading, setLoading] = useState(true);
    const [busy, setBusy] = useState(false);
    const [loadError, setLoadError] = useState("");
    const [error, setError] = useState("");

    useEffect(() => {

        const controller = new AbortController();

        async function loadComments() {

            try {
                const response = await fetch(
                    `${API_URL}/comments/memory/${memory.uuid}`,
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
                    setComments(data);
                }

            } catch {
                if (!controller.signal.aborted) {
                    setLoadError(
                        "Não foi possível carregar os comentários."
                    );
                }
            } finally {
                if (!controller.signal.aborted) {
                    setLoading(false);
                }
            }
        }

        loadComments();

        return () => controller.abort();

    }, [memory.uuid, token, logout]);

    async function handleSubmit(event) {

        event.preventDefault();

        if (busy || loading || loadError || !text.trim()) return;

        setBusy(true);
        setError("");

        const endpoint = editingID
            ? `/comments/update/${editingID}`
            : `/comments/publish/${memory.uuid}`;

        try {

            const response = await fetch(`${API_URL}${endpoint}`, {
                method: editingID ? "PATCH" : "POST",
                headers: {
                    Authorization: `Bearer ${token}`,
                    "Content-Type": "application/json"
                },
                body: JSON.stringify({
                    text: text.trim()
                })
            });

            if (response.status === 401) {
                logout();
                return;
            }

            const data = await response.json().catch(() => ({}));

            if (!response.ok) {
                setError(
                    data.message ||
                    "Não foi possível salvar o comentário."
                );
                return;
            }

            if (!data.uuid) {
                throw new Error();
            }

            const updatedComments = editingID
                ? comments.map(comment =>
                    comment.uuid === editingID
                        ? data
                        : comment
                )
                : [...comments, data];

            setComments(updatedComments);

            onCountChanged?.(updatedComments.length);

            setText("");
            setEditingID(null);

        } catch {
            setError("Não foi possível salvar o comentário.");
        } finally {
            setBusy(false);
        }
    }

    async function deleteComment(commentID) {

        if (busy) return;

        setBusy(true);
        setError("");

        try {

            const response = await fetch(
                `${API_URL}/comments/delete/${commentID}`,
                {
                    method: "DELETE",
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
                const data = await response.json().catch(() => ({}));

                setError(
                    data.message ||
                    "Não foi possível excluir o comentário."
                );
                return;
            }

            const updatedComments = comments.filter(
                comment => comment.uuid !== commentID
            );

            setComments(updatedComments);

            onCountChanged?.(updatedComments.length);

            if (editingID === commentID) {
                setEditingID(null);
                setText("");
            }

            setDeleteID(null);

        } catch {
            setError("Não foi possível excluir o comentário.");
        } finally {
            setBusy(false);
        }
    }

    function startEditing(comment) {
        setEditingID(comment.uuid);
        setText(comment.text);
        setDeleteID(null);
        setError("");
    }

    function cancelEditing() {
        setEditingID(null);
        setText("");
        setError("");
    }

    const orderedComments = [...comments].sort(
        (a, b) =>
            new Date(a.createdAt) - new Date(b.createdAt)
    );

    return (

        <MemoryDialog
            title={`Comentários (${comments.length})`}
            onClose={onClose}
            busy={busy}
        >

            <div className="comments-list">

                {loading ? (

                    <p className="comments-empty">
                        Carregando comentários...
                    </p>

                ) : loadError ? (

                    <p className="message error" role="alert">
                        {loadError}
                    </p>

                ) : comments.length === 0 ? (

                    <div className="comments-empty">
                        <MessageCircle size={36} />
                        <h3>Nenhum comentário ainda</h3>
                        <p>Seja o primeiro a comentar.</p>
                    </div>

                ) : (

                    orderedComments.map(comment => {

                        const isCommentOwner =
                            user.uuid === comment.author.uuid;

                        const isMemoryOwner =
                            user.uuid === author.uuid;

                        return (

                            <article
                                className="comment-card"
                                key={comment.uuid}
                            >

                                <header className="comment-header">

                                    <Link
                                        className="comment-user"
                                        to={`/profile/${comment.author.uuid}`}
                                        onClick={event => {
                                            if (busy) {
                                                event.preventDefault();
                                                return;
                                            }

                                            onClose();
                                        }}
                                    >

                                        <div className="comment-avatar">
                                            {comment.author.profilePicture ? (
                                                <img
                                                    src={comment.author.profilePicture}
                                                    alt={`Foto de ${comment.author.username}`}
                                                    loading="lazy"
                                                />
                                            ) : (
                                                <UserRound size={22} />
                                            )}
                                        </div>

                                        <div className="comment-author">
                                            <strong>
                                                {comment.author.name}
                                            </strong>

                                            <span>
                                                @{comment.author.username}
                                            </span>
                                        </div>

                                    </Link>

                                    <div className="comment-actions">

                                        {isCommentOwner && (
                                            <button
                                                type="button"
                                                aria-label="Editar comentário"
                                                disabled={busy}
                                                onClick={() => startEditing(comment)}
                                            >
                                                <Pencil size={16} />
                                            </button>
                                        )}

                                        {(isCommentOwner || isMemoryOwner) && (
                                            <button
                                                type="button"
                                                className="comment-delete"
                                                aria-label="Excluir comentário"
                                                disabled={busy}
                                                onClick={() => setDeleteID(comment.uuid)}
                                            >
                                                <Trash2 size={16} />
                                            </button>
                                        )}

                                    </div>

                                </header>

                                <p className="comment-text">
                                    {comment.text}
                                </p>

                                {comment.createdAt && (
                                    <time className="comment-date">
                                        {new Date(comment.createdAt)
                                            .toLocaleString("pt-BR", {
                                                dateStyle: "short",
                                                timeStyle: "short"
                                            })}
                                    </time>
                                )}

                                {deleteID === comment.uuid && (

                                    <div className="comment-confirm-delete">

                                        <p>Excluir este comentário?</p>

                                        <div>
                                            <button
                                                type="button"
                                                disabled={busy}
                                                onClick={() => setDeleteID(null)}
                                            >
                                                Cancelar
                                            </button>

                                            <button
                                                type="button"
                                                className="comment-confirm-btn"
                                                disabled={busy}
                                                onClick={() =>
                                                    deleteComment(comment.uuid)
                                                }
                                            >
                                                Excluir
                                            </button>
                                        </div>

                                    </div>

                                )}

                            </article>
                        );
                    })

                )}

            </div>

            {error && (
                <p className="message error" role="alert">
                    {error}
                </p>
            )}

            <form
                className="comment-form"
                onSubmit={handleSubmit}
            >

                {editingID && (
                    <div className="comment-editing">
                        <Pencil size={15} />

                        Editando comentário

                        <button
                            type="button"
                            disabled={busy}
                            aria-label="Cancelar edição"
                            onClick={cancelEditing}
                        >
                            <X size={18} />
                        </button>
                    </div>
                )}

                <textarea
                    value={text}
                    onChange={event => setText(event.target.value)}
                    placeholder="Deixe uma lembrança em palavras..."
                    aria-label="Seu comentário"
                    maxLength={500}
                    rows={3}
                    disabled={busy || loading || !!loadError}
                    required
                />

                <div className="comment-form-footer">

                    <span className="comment-counter">
                        {text.length}/500
                    </span>

                    <button
                        type="submit"
                        className="comment-submit"
                        disabled={
                            busy ||
                            loading ||
                            !!loadError ||
                            !text.trim()
                        }
                    >
                        {editingID
                            ? <Save size={18} />
                            : <Send size={18} />}

                        {busy
                            ? "Salvando..."
                            : editingID
                                ? "Salvar"
                                : "Comentar"}
                    </button>

                </div>

            </form>

        </MemoryDialog>

    );
}

export default CommentModal;