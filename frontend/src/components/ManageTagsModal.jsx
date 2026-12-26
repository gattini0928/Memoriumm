import { useEffect, useState } from "react";
import { useAuth } from "../contexts/AuthContext";

import {
    Tags,
    Plus,
    Pencil,
    Trash2,
    Globe,
    LockKeyhole,
    Save,
    X
} from "lucide-react";

import MemoryDialog from "./MemoryDialog";
import "../styles/manageTagsModal.css";

const API_URL = import.meta.env.VITE_API_URL;

const PRIVATE_TAG = "PRIVATE";

const EMPTY_TAG = {
    name: "",
    icon: "",
    visibility: PRIVATE_TAG
};

function ManageTagsModal({ onClose, onTagUpdated, onTagDeleted }) {

    const { token, logout } = useAuth();

    const [tags, setTags] = useState([]);

    const [formOpen, setFormOpen] = useState(false);
    const [editingID, setEditingID] = useState(null);
    const [deleteID, setDeleteID] = useState(null);

    const [draft, setDraft] = useState(EMPTY_TAG);

    const [loading, setLoading] = useState(true);
    const [busy, setBusy] = useState(false);
    const [loadError, setLoadError] = useState("");
    const [error, setError] = useState("");
    
    useEffect(() => {

        const controller = new AbortController();

        async function loadTags() {

            try {

                const response = await fetch(
                    `${API_URL}/tags/user/all`,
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
                    setTags(data);
                }

            } catch {
                if (!controller.signal.aborted) {
                    setLoadError(
                        "Não foi possível carregar suas tags."
                    );
                }
            } finally {
                if (!controller.signal.aborted) {
                    setLoading(false);
                }
            }
        }

        loadTags();

        return () => controller.abort();

    }, [token, logout]);

    function startCreating() {
        setDraft({ ...EMPTY_TAG });
        setEditingID(null);
        setDeleteID(null);
        setError("");
        setFormOpen(true);
    }

    function startEditing(tag) {
        setDraft({
            name: tag.name,
            icon: tag.icon || "",
            visibility: tag.visibility
        });

        setEditingID(tag.id);
        setDeleteID(null);
        setError("");
        setFormOpen(true);
    }

    function cancelForm() {
        setFormOpen(false);
        setEditingID(null);
        setDraft({ ...EMPTY_TAG });
        setError("");
    }

    async function handleSubmit(event) {

        event.preventDefault();

        if (busy || !draft.name.trim()) return;

        setBusy(true);
        setError("");

        const isEditing = editingID !== null;

        const endpoint = isEditing
            ? `/tags/update/${editingID}`
            : "/tags/register";

        const payload = {
            name: draft.name.trim(),
            icon: draft.icon.trim(),
            visibility: draft.visibility
        };

        try {

            const response = await fetch(
                `${API_URL}${endpoint}`,
                {
                    method: isEditing ? "PATCH" : "POST",
                    headers: {
                        Authorization: `Bearer ${token}`,
                        "Content-Type": "application/json"
                    },
                    body: JSON.stringify(payload)
                }
            );

            if (response.status === 401) {
                logout();
                return;
            }

            const data = await response.json().catch(() => ({}));

            if (!response.ok) {
                setError(
                    data.message ||
                    "Não foi possível salvar a tag."
                );
                return;
            }

            if (data.id == null) {
                throw new Error();
            }

            if (isEditing) {

                setTags(previous =>
                    previous.map(tag =>
                        tag.id === data.id ? data : tag
                    )
                );

                onTagUpdated?.(data);

            } else {

                setTags(previous => [...previous, data]);

            }

            cancelForm();

        } catch {
            setError("Não foi possível salvar a tag.");
        } finally {
            setBusy(false);
        }
    }

    async function deleteTag(tagID) {

        if (busy) return;

        setBusy(true);
        setError("");

        try {

            const response = await fetch(
                `${API_URL}/tags/delete/${tagID}`,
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
                    "Não foi possível excluir a tag."
                );

                return;
            }

            setTags(previous =>
                previous.filter(tag => tag.id !== tagID)
            );

            onTagDeleted?.(tagID);

            setDeleteID(null);

            if (editingID === tagID) {
                cancelForm();
            }

        } catch {
            setError("Não foi possível excluir a tag.");
        } finally {
            setBusy(false);
        }
    }

    const orderedTags = [...tags].sort(
        (a, b) => a.name.localeCompare(b.name, "pt-BR")
    );

    return (

        <MemoryDialog
            title="Minhas tags"
            onClose={onClose}
            busy={busy}
        >

            <div className="tag-manager-heading">
                <Tags size={18} />
                {tags.length} tags personalizadas
            </div>

            <div className="tag-manager-list">

                {loading ? (

                    <p className="tag-manager-empty">
                        Carregando tags...
                    </p>

                ) : loadError ? (

                    <p className="message error" role="alert">
                        {loadError}
                    </p>

                ) : tags.length === 0 ? (

                    <div className="tag-manager-empty">
                        <Tags size={36} />
                        <h3>Nenhuma tag personalizada</h3>
                        <p>Crie tags para organizar suas memórias.</p>
                    </div>

                ) : (

                    orderedTags.map(tag => (

                        <article
                            className="tag-manager-card"
                            key={tag.id}
                        >

                            <div className="tag-manager-row">

                                <div className="tag-manager-emoji">
                                    {tag.icon || <Tags size={22} />}
                                </div>

                                <div className="tag-manager-info">

                                    <strong>{tag.name}</strong>

                                    <span>
                                        {tag.visibility === "COMMUNITY" ? (
                                            <>
                                                <Globe size={14} />
                                                Comunidade
                                            </>
                                        ) : (
                                            <>
                                                <LockKeyhole size={14} />
                                                Privada
                                            </>
                                        )}
                                    </span>

                                </div>

                                <div className="tag-manager-actions">

                                    <button
                                        type="button"
                                        aria-label={`Editar ${tag.name}`}
                                        disabled={busy}
                                        onClick={() => startEditing(tag)}
                                    >
                                        <Pencil size={18} />
                                    </button>

                                    <button
                                        type="button"
                                        className="tag-manager-delete"
                                        aria-label={`Excluir ${tag.name}`}
                                        disabled={busy}
                                        onClick={() => setDeleteID(tag.id)}
                                    >
                                        <Trash2 size={18} />
                                    </button>

                                </div>

                            </div>

                            {deleteID === tag.id && (

                                <div className="tag-manager-confirm">

                                    <p>
                                        Excluir esta tag? Ela será removida
                                        também das memórias associadas.
                                    </p>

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
                                            className="tag-confirm-delete"
                                            disabled={busy}
                                            onClick={() => deleteTag(tag.id)}
                                        >
                                            Excluir
                                        </button>

                                    </div>

                                </div>

                            )}

                        </article>

                    ))

                )}

            </div>

            {error && (
                <p className="message error" role="alert">
                    {error}
                </p>
            )}

            {formOpen ? (

                <form
                    className="tag-manager-form"
                    onSubmit={handleSubmit}
                >

                    <h3>
                        {editingID !== null
                            ? "Editar tag"
                            : "Nova tag"}
                    </h3>

                    <label htmlFor="manager-tag-name">
                        Nome
                    </label>

                    <input
                        id="manager-tag-name"
                        value={draft.name}
                        onChange={event =>
                            setDraft(previous => ({
                                ...previous,
                                name: event.target.value
                            }))
                        }
                        maxLength={50}
                        required
                    />

                    <label htmlFor="manager-tag-icon">
                        Emoji
                    </label>

                    <input
                        id="manager-tag-icon"
                        placeholder="Ex.: 🌻"
                        value={draft.icon}
                        onChange={event =>
                            setDraft(previous => ({
                                ...previous,
                                icon: event.target.value
                            }))
                        }
                        maxLength={50}
                    />

                    <label htmlFor="manager-tag-visibility">
                        Visibilidade
                    </label>

                    <select
                        id="manager-tag-visibility"
                        value={draft.visibility}
                        onChange={event =>
                            setDraft(previous => ({
                                ...previous,
                                visibility: event.target.value
                            }))
                        }
                    >
                        <option value={PRIVATE_TAG}>
                            Privada
                        </option>
                        <option value="COMMUNITY">
                            Comunidade
                        </option>
                    </select>

                    <div className="memory-dialog-actions">

                        <button
                            type="button"
                            onClick={cancelForm}
                            disabled={busy}
                        >
                            <X size={18} />
                            Cancelar
                        </button>

                        <button
                            type="submit"
                            className="memory-dialog-save"
                            disabled={busy || !draft.name.trim()}
                        >
                            <Save size={18} />
                            {busy ? "Salvando..." : "Salvar"}
                        </button>

                    </div>

                </form>

            ) : (

                <button
                    type="button"
                    className="tag-manager-create"
                    disabled={busy || loading || !!loadError}
                    onClick={startCreating}
                >
                    <Plus size={20} />
                    Criar nova tag
                </button>

            )}

        </MemoryDialog>
    );
}

export default ManageTagsModal;