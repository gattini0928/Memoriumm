import { useState, useEffect } from "react";
import { useAuth } from "../contexts/AuthContext";
import FollowListModal from "../components/FollowListModal";
import CreateMemoryModal from "../components/CreateMemoryModal";

import {
    UserRound,
    CalendarDays,
    Pencil,
    Save,
    CheckCircle,
    X,
    Heart,
    MessageCircle,
    Leaf,
    Bookmark,
    Pin,
    Images,
    Camera,
    LockKeyhole,
    Globe,
    FileText,
    Users,
    UserRoundCheck,
    CircleAlert
} from "lucide-react";

import logo from "../assets/memoriumm-desktop.svg";
import "../styles/profile.css";

const API_URL = import.meta.env.VITE_API_URL;

function Profile() {

    const { user, token, updateUser, logout, refreshUser } = useAuth();

    const [editing, setEditing] = useState(false);
    const [saving, setSaving] = useState(false);
    const [error, setError] = useState("");
    const [success, setSuccess] = useState("");

    const [memories, setMemories] = useState([]);
    const [loadingMemories, setLoadingMemories] = useState(true);
    const [memoriesError, setMemoriesError] = useState("");

    const [uploadingPicture, setUploadingPicture] = useState(false);

    const [followModal, setFollowModal] = useState(null);

    const [createMemoryModal, setCreateMemoryModal] = useState(false);

    useEffect(() => {

    const controller = new AbortController();

    async function userMemories() {
            try {
                const response = await fetch(`${API_URL}/memories/me`, {
                    method: "GET",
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

                if (!controller.signal.aborted) {
                    setMemories(data);
                }

            } catch {
                if (!controller.signal.aborted) {
                    setMemoriesError("Não foi possível carregar as memórias.");
                }
            } finally {
                if (!controller.signal.aborted) {
                    setLoadingMemories(false);
                }
            }
        }

        userMemories();

        return () => controller.abort();

    }, [token, logout]);

        async function updateProfilePicture(event) {

            const photo = event.target.files[0];

            if (!photo) return;

            event.target.value = "";

            setError("");
            setSuccess("");
            setUploadingPicture(true);

            const formData = new FormData();

            formData.append("photo", photo);

            try {
                const response = await fetch(
                    `${API_URL}/users/me/profile-picture`,
                    {
                        method: "PUT",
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

                if (!response.ok) {
                    const data = await response.json().catch(() => ({}));

                    setError(
                        data.message ||
                        "Não foi possível alterar a foto de perfil."
                    );

                    return;
                }

                refreshUser();

                setSuccess("Foto de perfil atualizada com sucesso!");

            } catch {
                setError("Não foi possível conectar ao servidor.");
            } finally {
                setUploadingPicture(false);
            }
        }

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

            if (response.status === 401) {
                logout();
                return;
            }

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

        } catch (error) {
            console.error("Erro ao atualizar perfil:", error);
            setError("Não foi possível conectar ao servidor.");
        } finally {
            setSaving(false);
        }
    }

    function handleMemoryCreated(memory) {

        setMemories(previous => [
            { ...memory, favorited: false },
            ...previous.filter(item => item.uuid !== memory.uuid)
        ]);

        setCreateMemoryModal(false);
        setSuccess("Memória eternizada com sucesso!");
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

        {error && (
            <div className="error-message" role="alert">
                <CircleAlert size={20} />

                <span>{error}</span>

                <button
                    type="button"
                    onClick={() => setError("")}
                    aria-label="Fechar mensagem"
                >
                    <X size={18} />
                </button>
            </div>
        )}

            <section className="profile-card">
                <div className="profile-picture-container">

                    <input
                        type="file"
                        id="profile-picture"
                        accept="image/jpeg,image/png,image/webp"
                        onChange={updateProfilePicture}
                        disabled={uploadingPicture}
                        hidden
                    />

                    <label
                        htmlFor="profile-picture"
                        className="img-wrapper"
                        aria-label="Alterar foto de perfil"
                    >
                        {user.profilePicture ? (
                            <img
                                src={user.profilePicture}
                                alt="Foto de perfil"
                            />
                        ) : (
                            <UserRound size={64} />
                        )}

                        <span className="picture-overlay">
                            <Camera size={26} />
                        </span>

                    </label>

                    {uploadingPicture && (
                        <span className="picture-loading">
                            Enviando imagem...
                        </span>
                    )}

                </div>

                <h1>{user.name}</h1>

                <span className="username">
                    @{user.username}
                </span>

                <div className="follow-list">
                    <button
                        type="button"
                        onClick={() => setFollowModal("followers")}
                    >
                        <Users size={20} />
                        <strong>{user.followersCount}</strong>
                        <span>Seguidores</span>
                    </button>

                    <button
                        type="button"
                        onClick={() => setFollowModal("following")}
                    >
                        <UserRoundCheck size={20} />
                        <strong>{user.followingCount}</strong>
                        <span>Seguindo</span>
                    </button>
                </div>
                
                <p className="bio">
                    <FileText size={18} />
                    {user.bio || "Nenhuma biografia ainda."}
                </p>

                <span className="privacy">
                    {user.privacy === "PRIVATE" ? (
                        <>
                            <LockKeyhole size={15} />
                            Perfil privado
                        </>
                    ) : (
                        <>
                            <Globe size={15} />
                            Perfil público
                        </>
                    )}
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
    <button
        type="button"
        className="create-memory-button"
        disabled={loadingMemories}
        onClick={() => setCreateMemoryModal(true)}
    >
        <Leaf size={22} />
        Eternize um momento
    </button>
        <section className="profile-memories">

            <div className="memories-heading">
                <Images size={22} />
                <h2>Minhas memórias</h2>
                <span className="memories-length">{memories.length}</span>
            </div>

            {loadingMemories ? (
                <p className="memories-empty">
                    Carregando memórias...
                </p>
            ) : memoriesError ? (
                <p className="message error" role="alert">
                    {memoriesError}
                </p>
            ) : memories.length === 0 ? (
                <div className="memories-empty">
                    <Leaf size={40} />
                    <h3>Nenhuma memória ainda</h3>
                    <p>Toda história começa com uma lembrança.</p>
                </div>
            ) : (

                memories.map(memory => (

                    <article
                        className="memory-card"
                        key={memory.uuid}
                    >

                        {memory.pinned && (
                            <div className="memory-pinned">
                                <Pin size={14} />
                                Memória fixada
                            </div>
                        )}

                        <header className="memory-header">

                            <div className="memory-avatar">
                                {user.profilePicture ? (
                                    <img
                                        src={user.profilePicture}
                                        alt="Foto de perfil"
                                    />
                                ) : (
                                    <UserRound size={24} />
                                )}
                            </div>

                            <div className="memory-author">
                                <strong>{user.name}</strong>
                                <span>@{user.username}</span>
                            </div>

                            <time className="memory-date">
                                {new Date(memory.createdAt)
                                    .toLocaleDateString("pt-BR")}
                            </time>

                        </header>

                        <div className="memory-content">

                            <h3>{memory.title}</h3>

                            <p>{memory.description}</p>

                            {memory.photo && (
                                <img
                                    className="memory-photo"
                                    src={memory.photo}
                                    alt={memory.title}
                                    loading="lazy"
                                />
                            )}

                            <div className="memory-tags">
                                {memory.tags?.map(tag => (
                                    <span key={tag.id}>
                                        {tag.icon}{tag.name}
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

                    </article>

                ))

            )}

        </section>
        {followModal && (
            <FollowListModal
                initialType={followModal}
                onClose={() => setFollowModal(null)}
            />
        )}
        
        {createMemoryModal && (
            <CreateMemoryModal
                onClose={() => setCreateMemoryModal(false)}
                onMemoryCreated={handleMemoryCreated}
            />
        )}

        </main>
    );
}

export default Profile;