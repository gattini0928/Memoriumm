import { useEffect, useState } from "react";
import { Save, ImagePlus, Plus } from "lucide-react";
import { useAuth } from "../contexts/AuthContext";

import MemoryDialog from "./MemoryDialog";
import CreateTagModal from "./CreateTagModal";
import "../styles/createMemoryModal.css";

const API_URL = import.meta.env.VITE_API_URL;

function UpdateMemoryModal({ memory, onUpdated, onClose }) {

    const { token, logout } = useAuth();

    const [photo, setPhoto] = useState(null);
    const [preview, setPreview] = useState(null);

    const [tags, setTags] = useState(memory.tags || []);

    const [selectedTagIds, setSelectedTagIds] = useState(
        () => (memory.tags || []).map(tag => tag.id)
    );

    const [tagsLoading, setTagsLoading] = useState(true);
    const [tagsError, setTagsError] = useState("");

    const [saving, setSaving] = useState(false);
    const [error, setError] = useState("");

    const [createTagModal, setCreateTagModal] = useState(false);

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

                const data = await Promise.all(
                    responses.map(response => response.json())
                );

                const uniqueTags = new Map(
                    [
                        ...(memory.tags || []),
                        ...data.flat()
                    ].map(tag => [tag.id, tag])
                );

                if (!controller.signal.aborted) {
                    setTags([...uniqueTags.values()]);
                }

            } catch {
                if (!controller.signal.aborted) {
                    setTagsError("Não foi possível carregar as tags.");
                }
            } finally {
                if (!controller.signal.aborted) {
                    setTagsLoading(false);
                }
            }
        }

        loadTags();

        return () => controller.abort();

    }, [token, logout, memory.tags]);

    useEffect(() => {
        return () => {
            if (preview) URL.revokeObjectURL(preview);
        };
    }, [preview]);

    function handlePhotoChange(event) {

        const file = event.target.files[0] || null;

        setPhoto(file);

        setPreview(
            file ? URL.createObjectURL(file) : null
        );
    }

    function toggleTag(tagID) {

        setSelectedTagIds(previous =>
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

        setSelectedTagIds(previous =>
            previous.includes(tag.id)
                ? previous
                : [...previous, tag.id]
        );

        setCreateTagModal(false);
    }

    async function handleSubmit(event) {

        event.preventDefault();

        setSaving(true);
        setError("");

        const formData = new FormData(event.currentTarget);

        if (photo) {
            formData.append("photo", photo);
        }

        const originalTagIds =
            (memory.tags || []).map(tag => tag.id);

        const tagsChanged =
            originalTagIds.length !== selectedTagIds.length ||
            selectedTagIds.some(id => !originalTagIds.includes(id));

        if (tagsChanged) {
            formData.append("tagIds", selectedTagIds.join(","));
        }

        try {
            const response = await fetch(
                `${API_URL}/memories/me/${memory.uuid}`,
                {
                    method: "PATCH",
                    headers: {
                        Authorization: `Bearer ${token}`
                    },
                    body: formData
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
                    "Não foi possível atualizar a memória."
                );
                return;
            }

            if (data.uuid !== memory.uuid) {
                setError("Resposta inesperada do servidor.");
                return;
            }

            onUpdated(data);
            onClose();

        } catch {
            setError("Não foi possível conectar ao servidor.");
        } finally {
            setSaving(false);
        }
    }

    return (
        <>
        <MemoryDialog
            title="Editar memória"
            onClose={onClose}
            busy={saving}
            closeOnBackdrop={false}
        >

            {error && (
                <p className="message error" role="alert">
                    {error}
                </p>
            )}

            <form
                className="memory-edit-form"
                onSubmit={handleSubmit}
            >

                <label htmlFor="edit-memory-title">
                    Título
                </label>

                <input
                    id="edit-memory-title"
                    name="title"
                    defaultValue={memory.title}
                    maxLength={100}
                    required
                    onKeyDown={event => {
                        if (event.key === "Enter") {
                            event.preventDefault();
                        }
                    }}
                />

                <label className="memory-edit-image">

                    {(preview || memory.photo) && (
                        <img
                            src={preview || memory.photo}
                            alt="Prévia da memória"
                        />
                    )}

                    <span>
                        <ImagePlus size={18} />
                        Alterar imagem
                    </span>

                    <input
                        type="file"
                        accept="image/*"
                        onChange={handlePhotoChange}
                        hidden
                    />

                </label>

                <label htmlFor="edit-memory-description">
                    Descrição
                </label>

                <textarea
                    id="edit-memory-description"
                    name="description"
                    defaultValue={memory.description}
                    maxLength={1000}
                    rows={5}
                    required
                />

                <label htmlFor="edit-memory-visibility">
                    Privacidade
                </label>

                <select
                    id="edit-memory-visibility"
                    name="visibility"
                    defaultValue={memory.visibility}
                >
                    <option value="PUBLIC">Pública</option>
                    <option value="PRIVATE">Privada</option>
                </select>

                <span>Tags</span>

                {tagsLoading && <p>Carregando tags...</p>}

                {tagsError && (
                    <p className="message error" role="alert">
                        {tagsError}
                    </p>
                )}

                <div className="memory-edit-tags">

                    {tags.map(tag => (
                        <button
                            type="button"
                            key={tag.id}
                            aria-pressed={selectedTagIds.includes(tag.id)}
                            className={
                                selectedTagIds.includes(tag.id)
                                    ? "selected"
                                    : ""
                            }
                            disabled={tagsLoading || !!tagsError || saving}
                            onClick={() => toggleTag(tag.id)}
                        >
                            {tag.icon} {tag.name}
                        </button>
                    ))}

                </div>

                <button
                    type="button"
                    className="creation-add-tag"
                    disabled={tagsLoading || saving || !!tagsError}
                    onClick={() => setCreateTagModal(true)}
                >
                    <Plus size={18} />
                    Criar tag personalizada
                </button>

                <div className="memory-dialog-actions">

                    <button
                        type="button"
                        onClick={onClose}
                        disabled={saving}
                    >
                        Cancelar
                    </button>

                    <button
                        type="submit"
                        className="memory-dialog-save"
                        disabled={saving}
                    >
                        <Save size={18} />
                        {saving ? "Salvando..." : "Salvar alterações"}
                    </button>

                </div>

            </form>

                </MemoryDialog>

        {createTagModal && (
            <CreateTagModal
                onClose={() => setCreateTagModal(false)}
                onTagCreated={handleTagCreated}
            />
        )}

        </>
    );
}

export default UpdateMemoryModal;