import { useEffect, useRef, useState } from "react";
import { Tags, Plus, X } from "lucide-react";
import { useAuth } from "../contexts/AuthContext";
import "../styles/createMemoryModal.css";

const API_URL = import.meta.env.VITE_API_URL;

function CreateTagModal({ onClose, onTagCreated }) {

    const { token, logout } = useAuth();

    const dialogRef = useRef(null);

    const [name, setName] = useState("");
    const [icon, setIcon] = useState("🍁");
    const [visibility, setVisibility] = useState("PRIVATE");

    const [saving, setSaving] = useState(false);
    const [error, setError] = useState("");

    const emojis = [
        "🍁", "🍂", "🌻", "💜", "🌙",
        "🎹", "✨", "🌹", "📷", "☕",
        "🐻‍❄️", "✈️", "🎵", "💛", "🌲"
    ];

    useEffect(() => {
        const dialog = dialogRef.current;

        dialog.showModal();

        return () => dialog.close();
    }, []);

    function closeModal() {
        if (!saving) {
            dialogRef.current.close();
            onClose();
        }
    }

    async function createTag(event) {
        event.preventDefault();

        setSaving(true);
        setError("");

        try {
            const response = await fetch(`${API_URL}/tags/register`, {
                method: "POST",
                headers: {
                    Authorization: `Bearer ${token}`,
                    "Content-Type": "application/json"
                },
                body: JSON.stringify({
                    name: name.trim(),
                    icon,
                    visibility
                })
            });

            if (response.status === 401) {
                logout();
                return;
            }

            const data = await response.json().catch(() => ({}));

            if (!response.ok) {
                setError(data.message || "Não foi possível criar a tag.");
                return;
            }

            if (data.id == null) {
                setError("Resposta inesperada do servidor.");
                return;
            }

            dialogRef.current.close();
            onTagCreated(data);

        } catch {
            setError("Não foi possível conectar ao servidor.");
        } finally {
            setSaving(false);
        }
    }

    return (
        <dialog
            ref={dialogRef}
            className="creation-dialog tag-dialog"
            aria-labelledby="create-tag-title"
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
                    <Tags size={24} />

                    <h2 id="create-tag-title">Criar tag personalizada</h2>

                    <button
                        type="button"
                        onClick={closeModal}
                        disabled={saving}
                        aria-label="Fechar"
                    >
                        <X size={22} />
                    </button>
                </header>

                {error && (
                    <p className="error-message" role="alert">
                        {error}
                    </p>
                )}

                <form onSubmit={createTag} className="creation-form">

                    <div className="creation-field">
                        <label htmlFor="tag-name">Nome da tag</label>

                        <input
                            id="tag-name"
                            value={name}
                            onChange={event => setName(event.target.value)}
                            maxLength={50}
                            required
                        />
                    </div>

                    <div className="creation-field">

                        <label htmlFor="tag-icon">Ícone</label>

                        <input
                            id="tag-icon"
                            value={icon}
                            onChange={event => setIcon(event.target.value)}
                            maxLength={10}
                        />

                        <div className="creation-tags">
                            {emojis.map(emoji => (
                                <button
                                    key={emoji}
                                    type="button"
                                    className={`creation-tag ${
                                        icon === emoji ? "active" : ""
                                    }`}
                                    aria-pressed={icon === emoji}
                                    onClick={() => setIcon(emoji)}
                                >
                                    {emoji}
                                </button>
                            ))}
                        </div>

                    </div>

                    <div className="creation-field">

                        <label htmlFor="tag-visibility">Visibilidade</label>

                        <select
                            id="tag-visibility"
                            value={visibility}
                            onChange={event => setVisibility(event.target.value)}
                        >
                            <option value="PRIVATE">Privada</option>
                            <option value="COMMUNITY">Comunidade</option>
                        </select>

                    </div>

                    <div className="creation-tag-preview">
                        <span>Prévia:</span>
                        <span className="creation-tag active">
                            {icon} {name || "Minha tag"}
                        </span>
                    </div>

                    <button
                        type="submit"
                        className="creation-primary"
                        disabled={saving || !name.trim()}
                    >
                        <Plus size={18} />
                        {saving ? "Criando..." : "Criar tag"}
                    </button>

                </form>

            </div>

        </dialog>
    );
}

export default CreateTagModal;