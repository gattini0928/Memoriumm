import { useEffect, useState } from "react";
import { useAuth } from "../contexts/AuthContext";
import { Link } from "react-router-dom";
import FollowButton from "./FollowButton";
import { useFollowStatus } from "../hooks/useFollowStatus";

import {
    Users,
    UserRoundCheck,
    UserRound,
    X
} from "lucide-react";

import "../styles/followListModal.css";

const API_URL = import.meta.env.VITE_API_URL;

function FollowListModal({ profile, initialType, onClose }) {
    const { user, token, logout } = useAuth();

    const [type, setType] = useState(initialType);
    const [users, setUsers] = useState([]);
    const [loading, setLoading] = useState(true);
    const [error, setError] = useState("");
    const {
        followStatus,
        getStatus,
        toggleFollow,
        changingID,
        followError
    } = useFollowStatus();

    useEffect(() => {

        const controller = new AbortController();

        async function loadUsers() {

            setLoading(true);
            setError("");

            try {
                const response = await fetch(
                    `${API_URL}/users/${profile.uuid}/${type}`,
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
                    setUsers(data);
                }

            } catch {
                if (!controller.signal.aborted) {
                    setError("Não foi possível carregar os usuários.");
                }
            } finally {
                if (!controller.signal.aborted) {
                    setLoading(false);
                }
            }
        }

        loadUsers();

        return () => controller.abort();

    }, [profile.uuid, token, type, logout]);

    const visibleUsers =
        profile.uuid === user.uuid &&
        type === "following" &&
        followStatus
            ? users.filter(person =>
                followStatus.following.includes(person.uuid)
            )
            : users;

    return (
        <div
            className="follow-modal-overlay"
            onClick={onClose}
        >

            <section
                className="follow-modal"
                role="dialog"
                aria-modal="true"
                aria-labelledby="follow-modal-title"
                onClick={event => event.stopPropagation()}
            >

                <header className="follow-modal-header">

                    <h2 id="follow-modal-title">
                        Conexões
                    </h2>

                    <button
                        type="button"
                        onClick={onClose}
                        aria-label="Fechar"
                    >
                        <X size={24} />
                    </button>

                </header>

                <div className="follow-modal-tabs">

                    <button
                        type="button"
                        className={type === "followers" ? "active" : ""}
                        onClick={() => setType("followers")}
                    >
                        <Users size={18} />
                        Seguidores ({profile.followersCount})
                    </button>

                    <button
                        type="button"
                        className={type === "following" ? "active" : ""}
                        onClick={() => setType("following")}
                    >
                        <UserRoundCheck size={18} />
                        Seguindo ({profile.followingCount})
                    </button>

                </div>

                {followError && (
                    <p className="message error" role="alert">
                        {followError}
                    </p>
                )}

                <div className="follow-modal-list">

                    {loading ? (

                        <p className="follow-modal-empty">
                            Carregando...
                        </p>

                    ) : error ? (

                        <p className="message error" role="alert">
                            {error}
                        </p>

                    ) : visibleUsers.length === 0 ? (

                        <p className="follow-modal-empty">
                            {type === "followers"
                                ? "Nenhum seguidor ainda."
                                : "Nenhum usuário seguido ainda."}
                        </p>

                    ) : (

                   visibleUsers.map(person => (

                    <article
                        className="follow-user"
                        key={person.uuid}
                    >

                        <Link
                            to={`/profile/${person.uuid}`}
                            className="follow-user-link"
                            onClick={onClose}
                        >

                            <div className="follow-user-avatar">

                                {person.profilePicture ? (
                                    <img
                                        src={person.profilePicture}
                                        alt={`Foto de ${person.username}`}
                                    />
                                ) : (
                                    <UserRound size={25} />
                                )}

                            </div>

                            <div className="follow-user-info">

                                <strong>@{person.username}</strong>

                                <span>{person.name}</span>

                            </div>

                        </Link>

                        {person.uuid !== user.uuid && (
                            <FollowButton
                                status={getStatus(person.uuid)}
                                followBack={
                                    profile.uuid === user.uuid &&
                                    type === "followers"
                                }
                                loading={changingID === person.uuid}
                                disabled={changingID !== null}
                                onClick={() => toggleFollow(person.uuid)}
                            />
                        )}

                        </article>

                        ))

                    )}

                </div>

            </section>

        </div>
    );
}

export default FollowListModal;