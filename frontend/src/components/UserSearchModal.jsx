import { useEffect, useState } from "react";
import { Link } from "react-router-dom";
import { Search, Users, UserRound } from "lucide-react";

import { useAuth } from "../contexts/AuthContext";
import { useFollowStatus } from "../hooks/useFollowStatus";

import MemoryDialog from "./MemoryDialog";
import FollowButton from "./FollowButton";

import "../styles/userSearchModal.css";

const API_URL = import.meta.env.VITE_API_URL;

function UserSearchModal({ onClose }) {

    const { token, logout } = useAuth();

    const [query, setQuery] = useState("");
    const [searchUsers, setSearchUsers] = useState([]);
    const [loading, setLoading] = useState(false);
    const [error, setError] = useState("");

    const {
        getStatus,
        toggleFollow,
        changingID,
        followError
    } = useFollowStatus();

    const searchTerm = query.trim();

    function handleQueryChange(event) {

        const value = event.target.value;

        setQuery(value);

        if (value.trim() === searchTerm) return;

        setSearchUsers([]);
        setError("");
        setLoading(value.trim().length >= 2);
    }

    useEffect(() => {

        if (searchTerm.length < 2) return;

        const controller = new AbortController();

        async function loadUsers() {

            try {

                const response = await fetch(
                    `${API_URL}/users/search?query=${encodeURIComponent(searchTerm)}`,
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
                    setSearchUsers(data);
                }

            } catch {

                if (!controller.signal.aborted) {
                    setError(
                        "Não foi possível pesquisar usuários."
                    );
                }

            } finally {

                if (!controller.signal.aborted) {
                    setLoading(false);
                }
            }
        }

        const timeout = setTimeout(loadUsers, 350);

        return () => {
            clearTimeout(timeout);
            controller.abort();
        };

    }, [searchTerm, token, logout]);

    return (

        <MemoryDialog
            title="Encontrar pessoas"
            onClose={onClose}
        >

            <div className="user-search-input">

                <Search size={20} />

                <input
                    type="search"
                    value={query}
                    onChange={handleQueryChange}
                    placeholder="Nome ou nome de usuário..."
                    aria-label="Pesquisar usuários"
                    autoFocus
                />

            </div>

            {followError && (
                <p className="message error" role="alert">
                    {followError}
                </p>
            )}

            <div className="user-search-results">

                {searchTerm.length < 2 ? (

                    <div className="user-search-empty">

                        <Users size={40} />

                        <h3>Encontre novas conexões</h3>

                        <p>Digite pelo menos dois caracteres.</p>

                    </div>

                ) : loading ? (

                    <p className="user-search-empty" role="status">
                        Pesquisando usuários...
                    </p>

                ) : error ? (

                    <p className="message error" role="alert">
                        {error}
                    </p>

                ) : searchUsers.length === 0 ? (

                    <div className="user-search-empty">

                        <Search size={36} />

                        <h3>Nenhum usuário encontrado</h3>

                        <p>Tente outro nome ou username.</p>

                    </div>

                ) : (

                    <>

                        <p className="user-search-count">
                            {searchUsers.length} 
                            {searchUsers.length === 1
                                ? " usuário encontrado"
                                : " usuários encontrados"}
                        </p>

                        {searchUsers.map(person => (

                            <article
                                key={person.uuid}
                                className="user-search-card"
                            >

                                <Link
                                    to={`/profile/${person.uuid}`}
                                    className="user-search-profile"
                                    onClick={onClose}
                                >

                                    <div className="user-search-avatar">

                                        {person.profilePicture ? (

                                            <img
                                                src={person.profilePicture}
                                                alt={`Foto de ${person.username}`}
                                                loading="lazy"
                                            />

                                        ) : (

                                            <UserRound size={26} />

                                        )}

                                    </div>

                                    <div className="user-search-info">

                                        <strong>{person.name}</strong>

                                        <span>@{person.username}</span>

                                    </div>

                                </Link>

                                <FollowButton
                                    status={getStatus(person.uuid)}
                                    followBack={false}
                                    loading={changingID === person.uuid}
                                    disabled={changingID !== null}
                                    onClick={() => toggleFollow(person.uuid)}
                                />

                            </article>

                        ))}

                    </>

                )}

            </div>

        </MemoryDialog>

    );
}

export default UserSearchModal;