import { useEffect, useState } from "react";
import { useParams, Navigate } from "react-router-dom";
import { useAuth } from "../contexts/AuthContext";
import MemoryCard from "../components/MemoryCard";
import FollowListModal from "../components/FollowListModal";

import {
    UserRound,
    Users,
    UserRoundCheck,
    LockKeyhole,
    Globe,
    FileText,
    CalendarDays,
    Images,
    Leaf,
} from "lucide-react";

import logo from "../assets/memoriumm-desktop.svg";
import "../styles/profile.css";

const API_URL = import.meta.env.VITE_API_URL;

function UserProfile() {

    const { userID } = useParams();
    const { user } = useAuth();

    if (userID === user.uuid) {
        return <Navigate to="/profile" replace />;
    }

    return <VisitedProfile key={userID} userID={userID} />;
}

function VisitedProfile({ userID }) {

    const { token, logout } = useAuth();

    const [profile, setProfile] = useState(null);
    const [memories, setMemories] = useState([]);
    const [loading, setLoading] = useState(true);
    const [error, setError] = useState("");
    const [followModal, setFollowModal] = useState(null);

    useEffect(() => {

        const controller = new AbortController();

        async function loadProfile() {

            try {

                const [profileResponse, memoriesResponse] =
                    await Promise.all([

                        fetch(`${API_URL}/users/${userID}`, {
                            headers: {
                                Authorization: `Bearer ${token}`
                            },
                            signal: controller.signal
                        }),

                        fetch(`${API_URL}/memories/user/${userID}`, {
                            headers: {
                                Authorization: `Bearer ${token}`
                            },
                            signal: controller.signal
                        })

                    ]);

                if (controller.signal.aborted) return;

                if (
                    profileResponse.status === 401 ||
                    memoriesResponse.status === 401
                ) {
                    logout();
                    return;
                }

                if (profileResponse.status === 404) {
                    setError("Usuário não encontrado.");
                    return;
                }

                if (
                    !profileResponse.ok ||
                    !memoriesResponse.ok
                ) {
                    throw new Error();
                }

                const [profileData, memoriesData] =
                    await Promise.all([
                        profileResponse.json(),
                        memoriesResponse.json()
                    ]);

                if (!controller.signal.aborted) {
                    setProfile(profileData);
                    setMemories(memoriesData);
                }

            } catch {

                if (!controller.signal.aborted) {
                    setError("Não foi possível carregar o perfil.");
                }

            } finally {

                if (!controller.signal.aborted) {
                    setLoading(false);
                }

            }
        }

        loadProfile();

        return () => controller.abort();

    }, [userID, token, logout]);

    if (loading) {
        return (
            <main className="profile-page">
                <p>Carregando perfil...</p>
            </main>
        );
    }

    if (error) {
        return (
            <main className="profile-page">
                <p className="error-message" role="alert">{error}</p>
            </main>
        );
    }

    const orderedMemories = [...memories].sort((a, b) =>
        Number(b.pinned) - Number(a.pinned) ||
        new Date(b.createdAt) - new Date(a.createdAt)
    );

    function handleMemoryUpdated(updatedMemory) {
        setMemories(previous =>
            previous.map(memory =>
                memory.uuid === updatedMemory.uuid
                    ? updatedMemory
                    : memory
            )
        );
    }

    return (
        <main className="profile-page">

            <img
                src={logo}
                className="profile-logo"
                alt="Memoriumm"
            />

            <section className="profile-card">

                <div className="img-wrapper">

                    {profile.profilePicture ? (
                        <img
                            src={profile.profilePicture}
                            alt={`Foto de ${profile.username}`}
                        />
                    ) : (
                        <UserRound size={64} />
                    )}

                </div>

                <h1>{profile.name}</h1>

                <span className="username">
                    @{profile.username}
                </span>

                <div className="follow-list">
                    <button
                        type="button"
                        onClick={() => setFollowModal("followers")}
                    >
                        <Users size={18} />
                        <strong>{profile.followersCount}</strong>
                        seguidores
                    </button>

                    <button
                        type="button"
                        onClick={() => setFollowModal("following")}
                    >
                        <UserRoundCheck size={18} />
                        <strong>{profile.followingCount}</strong>
                        seguindo
                    </button>

                </div>

                <p className="bio">
                    <FileText size={18} />
                    {profile.bio || "Nenhuma biografia ainda."}
                </p>

                <span className="privacy">

                    {profile.privacy === "PRIVATE" ? (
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

                {profile.createdAt && (
                    <span className="registered-date">
                        <CalendarDays size={18} />

                        Membro desde: {
                            new Date(profile.createdAt)
                                .toLocaleDateString("pt-BR")
                        }
                    </span>
                )}

            </section>

            <section className="profile-memories">

                <div className="memories-heading">
                    <Images size={22} />
                    <h2>Memórias</h2>
                    <span>{memories.length}</span>
                </div>

                {memories.length === 0 ? (

                    <div className="memories-empty">
                        <Leaf size={40} />
                        <h3>Nenhuma memória disponível</h3>
                        <p>Não há memórias disponíveis para você.</p>
                    </div>

                ) : (
                    orderedMemories.map(memory => (
                        <MemoryCard
                            key={memory.uuid}
                            memory={memory}
                            author={profile}
                            onUpdated={handleMemoryUpdated}
                        />
                    ))
                )}

            </section>

            {followModal && (
                <FollowListModal
                    profile={profile}
                    initialType={followModal}
                    onClose={() => setFollowModal(null)}
                />
            )}

        </main>
    );
}

export default UserProfile;