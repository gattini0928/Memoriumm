import { useEffect, useRef, useState } from "react";
import { Leaf, ImagePlus, Tags, Plus, Search, Check, X } from "lucide-react";

import { useAuth } from "../contexts/AuthContext";
import CreateTagModal from "./CreateTagModal";
import "../styles/createMemoryModal.css";

const API_URL = import.meta.env.VITE_API_URL;

function CreateMemoryModal({ onClose, onMemoryCreated }) {

    const { token, logout } = useAuth();

    const dialogRef = useRef(null);

    const [title, setTitle] = useState("");
    const [description, setDescription] = useState("");
    const [preview, setPreview] = useState("");

    const [tags, setTags] = useState([]);
    const [selectedTags, setSelectedTags] = useState([]);
    const [search, setSearch] = useState("");
    const [loadingTags, setLoadingTags] = useState(true);
    const [tagError, setTagError] = useState("");

    const [createTagModal, setCreateTagModal] = useState(false);

    const [saving, setSaving] = useState(false);
    const [error, setError] = useState("");

    const tagGroups = [
        { type: "DEFAULT", label: "Tags padrão" },
        { type: "COMMUNITY", label: "Comunidade" },
        { type: "PRIVATE", label: "Minhas tags privadas" }
    ];

    useEffect(() => {
        const dialog = dialogRef.current;

        dialog.showModal();

        return () => dialog.close();
    }, []);

    useEffect(() => {

        const controller = new AbortController();

        async function loadTags() {

            try {
                const endpoints = [
                    "/tags/all/default",
                    "/tags/all",
                    "/tags/user/all"
                ];

                const responses = await Promise.all(
                    endpoints.map(endpoint =>
                        fetch(`${API_URL}${endpoint}`, {
                            headers: {
                                Authorization: `Bearer ${token}`
                            },
                            signal: controller.signal
                        })
                    )
                );

                if (controller.signal.aborted) return;

                if (responses.some(response => response.status === 401)) {
                    logout();
                    return;
                }

                if (responses.some(response => !response.ok)) {
                    throw new Error();
                }

                const results = await Promise.all(
                    responses.map(response => response.json())
                );

                const uniqueTags = [
                    ...new Map(
                        results.flat().map(tag => [tag.id, tag])
                    ).values()
                ];

                if (!controller.signal.aborted) {
                    setTags(uniqueTags);
                }

            } catch {
                if (!controller.signal.aborted) {
                    setTagError("Não foi possível carregar as tags.");
                }
            } finally {
                if (!controller.signal.aborted) {
                    setLoadingTags(false);
                }
            }
        }

        loadTags();

        return () => controller.abort();

    }, [token, logout]);

    useEffect(() => {
        return () => {
            if (preview) {
                URL.revokeObjectURL(preview);
            }
        };
    }, [preview]);

    function previewPhoto(event) {

        const photo = event.target.files[0];

        setPreview(photo ? URL.createObjectURL(photo) : "");
    }

    function toggleTag(tagID) {

        setSelectedTags(previous =>
            previous.includes(tagID)
                ? previous.filter(id => id !== tagID)
                : [...previous, tagID]
        );
    }

    function handleTagCreated(tag) {

        setTags(previous => [
            ...previous.filter(item => item.id !== tag.id),
            tag
        ]);

        setSelectedTags(previous =>
            previous.includes(tag.id)
                ? previous
                : [...previous, tag.id]
        );

        setCreateTagModal(false);
        setSearch("");
    }

    function closeModal() {
        if (!saving) {
            dialogRef.current.close();
            onClose();
        }
    }

    async function publishMemory(event) {

        event.preventDefault();

        setError("");
        setSaving(true);

        const formData = new FormData(event.currentTarget);

        selectedTags.forEach(tagID => {
            formData.append("tagIds", String(tagID));
        });

        try {
            const response = await fetch(`${API_URL}/memories/publish`, {
                method: "POST",
                headers: {
                    Authorization: `Bearer ${token}`
                },
                body: formData
            });

            if (response.status === 401) {
                logout();
                return;
            }

            const data = await response.json().catch(() => ({}));

            if (!response.ok) {
                setError(
                    data.message ||
                    "Não foi possível publicar a memória."
                );
                return;
            }

            if (!data.uuid) {
                setError(
                    "Resposta inesperada. Confira suas memórias antes de tentar novamente."
                );
                return;
            }

            dialogRef.current.close();
            onMemoryCreated(data);

        } catch {
            setError("Não foi possível conectar ao servidor.");
        } finally {
            setSaving(false);
        }
    }

    return (
        <>

            <dialog
                ref={dialogRef}
                className="creation-dialog"
                aria-labelledby="create-memory-title"
                onCancel={event => {
                    event.preventDefault();
                    closeModal();
                }}
                onClick={event => {
                    if (event.target === event.currentTarget) {
                        closeModal();
                    }
                }}
            >

                <div className="creation-panel">

                    <header className="creation-header">

                        <Leaf size={25} />

                        <h2 id="create-memory-title">
                            Eternize um momento
                        </h2>

                        <button
                            type="button"
                            onClick={closeModal}
                            disabled={saving}
                            aria-label="Fechar"
                        >
                            <X size={23} />
                        </button>

                    </header>

                    {error && (
                        <p className="error-message" role="alert">
                            {error}
                        </p>
                    )}

                    <form
                        onSubmit={publishMemory}
                        className="creation-form"
                    >

                        <label className="creation-photo">

                            <input
                                type="file"
                                name="photo"
                                accept="image/jpeg,image/png,image/webp"
                                onChange={previewPhoto}
                                required
                            />

                            {preview ? (
                                <img src={preview} alt="Prévia da memória" />
                            ) : (
                                <>
                                    <ImagePlus size={40} />
                                    <strong>Escolher fotografia</strong>
                                    <span>JPG, PNG ou WebP</span>
                                </>
                            )}

                        </label>

                        <div className="creation-field">

                            <label htmlFor="memory-title">Título</label>

                            <input
                                id="memory-title"
                                name="title"
                                value={title}
                                onChange={event => setTitle(event.target.value)}
                                placeholder="Dê um nome a esse momento..."
                                maxLength={100}
                                required
                            />

                            <span className="creation-count">
                                {title.length}/100
                            </span>

                        </div>

                        <div className="creation-field">

                            <label htmlFor="memory-description">
                                Descrição
                            </label>

                            <textarea
                                id="memory-description"
                                name="description"
                                value={description}
                                onChange={event => setDescription(event.target.value)}
                                placeholder="O que torna esse momento especial?"
                                rows={4}
                                maxLength={1000}
                                required
                            />

                            <span className="creation-count">
                                {description.length}/1000
                            </span>

                        </div>

                        <div className="creation-field">

                            <div className="creation-tags-heading">
                                <Tags size={18} />
                                <span>Tags</span>
                                <small>{selectedTags.length} selecionadas</small>
                            </div>

                            <div className="creation-search">
                                <Search size={18} />

                                <input
                                    value={search}
                                    onChange={event => setSearch(event.target.value)}
                                    placeholder="Pesquisar tags..."
                                    aria-label="Pesquisar tags"
                                />
                            </div>

                            {loadingTags && <p>Carregando tags...</p>}

                            {tagError && (
                                <p role="alert">{tagError}</p>
                            )}

                            {tagGroups.map(group => {

                                const groupTags = tags.filter(tag =>
                                    tag.visibility === group.type &&
                                    tag.name.toLowerCase().includes(
                                        search.toLowerCase()
                                    )
                                );

                                if (groupTags.length === 0) return null;

                                return (
                                    <div className="creation-tag-group" key={group.type}>

                                        <span>{group.label}</span>

                                        <div className="creation-tags">

                                            {groupTags.map(tag => (

                                                <button
                                                    key={tag.id}
                                                    type="button"
                                                    className={`creation-tag ${
                                                        selectedTags.includes(tag.id)
                                                            ? "active"
                                                            : ""
                                                    }`}
                                                    aria-pressed={selectedTags.includes(tag.id)}
                                                    onClick={() => toggleTag(tag.id)}
                                                >
                                                    {tag.icon} {tag.name}

                                                    {selectedTags.includes(tag.id) && (
                                                        <Check size={14} />
                                                    )}
                                                </button>

                                            ))}

                                        </div>

                                    </div>
                                );
                            })}

                            <button
                                type="button"
                                className="creation-add-tag"
                                disabled={loadingTags || saving}
                                onClick={() => setCreateTagModal(true)}
                            >
                                <Plus size={18} />
                                Criar tag personalizada
                            </button>

                        </div>

                        <div className="creation-field">

                            <label htmlFor="memory-visibility">
                                Visibilidade
                            </label>

                            <select
                                id="memory-visibility"
                                name="visibility"
                                defaultValue="PUBLIC"
                            >
                                <option value="PUBLIC">Pública</option>
                                <option value="PRIVATE">Privada</option>
                            </select>

                        </div>

                        <div className="creation-actions">

                            <button
                                type="button"
                                className="creation-secondary"
                                onClick={closeModal}
                                disabled={saving}
                            >
                                Cancelar
                            </button>

                            <button
                                type="submit"
                                className="creation-primary"
                                disabled={saving}
                            >
                                <Leaf size={19} />
                                {saving
                                    ? "Eternizando..."
                                    : "Eternizar memória"}
                            </button>

                        </div>

                    </form>

                </div>

            </dialog>

            {createTagModal && (
                <CreateTagModal
                    onClose={() => setCreateTagModal(false)}
                    onTagCreated={handleTagCreated}
                />
            )}

        </>
    );
}

export default CreateMemoryModal;