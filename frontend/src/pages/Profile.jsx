import { useState } from "react";
import { useAuth } from "../contexts/AuthContext";

import {
    UserRound,
    CalendarDays,
    Pencil,
    Save,
    CheckCircle,
    X
} from "lucide-react";

import logo from "../assets/memoriumm-desktop.svg";
import "../styles/profile.css";

const API_URL = import.meta.env.VITE_API_URL;

function Profile() {

    const { user, token, updateUser } = useAuth();
    const [editing, setEditing] = useState(false);
    const [saving, setSaving] = useState(false);
    const [error, setError] = useState("");
    const [success, setSuccess] = useState("");

    async function updateProfile(event) {
        event.preventDefault();

        setError("");
        setSuccess("");
        setSaving(true);

        const formData = new FormData(event.currentTarget);

        const payload = {
            name: formData.get("name"),
            username: formData.get("username"),
            bio: formData.get("bio"),
            privacy: formData.get("privacy")
        };

        try {
            const response = await fetch(`${API_URL}/users/me`, {
                method: "PATCH",
                headers: {
                    "Authorization": `Bearer ${token}`,
                    "Content-Type": "application/json"
                },
                body: JSON.stringify(payload)
            });

            const data = await response.json().catch(() => ({}));

            if (!response.ok) {
                setError(
                    data.message ||
                    Object.values(data.errors || {})[0] ||
                    "Não foi possível atualizar o perfil."
                );
                return;
            }

            if (!data.uuid) {
                setError("Resposta inválida do servidor.");
                return;
            }

            updateUser(data);

            setEditing(false);
            setSuccess("Perfil atualizado com sucesso!");

        } catch {
            setError("Não foi possível conectar ao servidor.");
        } finally {
            setSaving(false);
        }
    }

    return (
        <main className="profile-page">

        <img
            src={logo}
            className="profile-logo"
            alt="Memoriumm"
        />

        {success && (
            <div className="success-message" role="status">
                <CheckCircle size={20} />

                <span>{success}</span>

                <button
                    type="button"
                    onClick={() => setSuccess("")}
                    aria-label="Fechar mensagem"
                >
                    <X size={18} />
                </button>
            </div>
        )}

            <section className="profile-card">

                <div className="img-wrapper">
                    {user.profilePicture ? (
                        <img
                            src={user.profilePicture}
                            alt="Foto de perfil"
                        />
                    ) : (
                        <UserRound size={64} />
                    )}
                </div>

                <h1>{user.name}</h1>

                <span className="username">
                    @{user.username}
                </span>

                <div className="follow-list">
                    <span>{user.followersCount} seguidores</span>
                    <span>{user.followingCount} seguindo</span>
                </div>

                <p className="bio">
                    {user.bio || "Nenhuma biografia ainda."}
                </p>

                <span className="privacy">
                    {user.privacy === "PRIVATE"
                        ? "Perfil privado"
                        : "Perfil público"}
                </span>

                {user.createdAt && (
                    <span className="registered-date">
                        <CalendarDays size={18} />

                        Membro desde: {
                            new Date(user.createdAt)
                                .toLocaleDateString("pt-BR")
                        }
                    </span>
                )}
                

{error && (
    <p className="message error" role="alert">
        {error}
    </p>
)}

{editing ? (

    <form
        onSubmit={updateProfile}
        className="profile-form"
    >

        <div className="profile-field">
            <label htmlFor="name">Nome</label>

            <input
                id="name"
                name="name"
                defaultValue={user.name}
                maxLength={100}
                required
            />
        </div>

        <div className="profile-field">
            <label htmlFor="username">
                Nome de usuário
            </label>

            <input
                id="username"
                name="username"
                defaultValue={user.username}
                maxLength={100}
                required
            />
        </div>

        <div className="profile-field">
            <label htmlFor="bio">Biografia</label>

            <textarea
                id="bio"
                name="bio"
                defaultValue={user.bio || ""}
                maxLength={300}
                rows={4}
                placeholder="Conte um pouco sobre você..."
            />
        </div>

        <div className="profile-field">
            <label htmlFor="privacy">
                Privacidade
            </label>

            <select
                id="privacy"
                name="privacy"
                defaultValue={user.privacy}
            >
                <option value="PUBLIC">Público</option>
                <option value="PRIVATE">Privado</option>
            </select>
        </div>

        <div className="profile-actions">

            <button
                type="button"
                className="profile-cancel"
                disabled={saving}
                onClick={() => {
                    setEditing(false);
                    setError("");
                }}
            >
                <X size={18} />
                Cancelar
            </button>

            <button
                type="submit"
                className="profile-save"
                disabled={saving}
            >
                <Save size={18} />
                {saving ? "Salvando..." : "Salvar"}
            </button>

        </div>

    </form>

) : (

    <button
        type="button"
        className="profile-edit"
        onClick={() => {
            setSuccess("");
            setEditing(true);
        }}
    >
        <Pencil size={18} />
        Editar perfil
    </button>

)}

            </section>
        </main>
    );
}

export default Profile;