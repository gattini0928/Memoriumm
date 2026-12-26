import { NavLink } from "react-router-dom";
import { useAuth } from "../contexts/AuthContext";
import { useState } from "react";
import NotificationsModal from "./NotificationsModal";
import { useFollowRequests } from "../hooks/useFollowRequests";
import UserSearchModal from "./UserSearchModal";

import {
    House,
    UserRound,
    Images,
    Bell,
    Settings,
    LogOut,
    Search
} from "lucide-react";

import logo from "../assets/memoriumm-desktop.svg";
import "../styles/navbar.css";

function Navbar() {

    const { logout } = useAuth();

    const [notificationsOpen, setNotificationsOpen] = useState(false);

    const [searchOpen, setSearchOpen] = useState(false);

    const {
        requests,
        loading,
        error,
        processingID,
        loadRequests,
        respondToRequest
    } = useFollowRequests();

    return (
        <nav className="navbar" aria-label="Navegação principal">

            <img
                src={logo}
                className="navbar-logo"
                alt="Memoriumm"
            />

            <div className="navbar-links">

                <NavLink to="/feed">
                    <House size={24} />
                    <span>Feed</span>
                </NavLink>

                <button
                    type="button"
                    className={`nav-link search-trigger ${searchOpen ? "active" : ""}`}
                    onClick={() => setSearchOpen(true)}
                    aria-label="Pesquisar usuários"
                    aria-haspopup="dialog"
                    aria-expanded={searchOpen}
                >
                    <Search size={24} />
                    <span>Pesquisar</span>
                </button>

                <NavLink to="/profile">
                    <UserRound size={24} />
                    <span>Perfil</span>
                </NavLink>

                <NavLink to="/gallery">
                    <Images size={24} />
                    <span>Galeria</span>
                </NavLink>

                <button
                    type="button"
                    className={`nav-link notification-trigger ${notificationsOpen ? "active" : ""}`}
                    aria-label={`Notificações: ${requests.length} solicitações pendentes`}
                    onClick={() => {
                        loadRequests();
                        setNotificationsOpen(true);
                    }}
                    aria-haspopup="dialog"
                    aria-expanded={notificationsOpen}
                >
                    <span className="notification-icon">
                        <Bell size={24} />

                        {requests.length > 0 && (
                            <span className="notification-badge">
                                {requests.length > 99 ? "99+" : requests.length}
                            </span>
                        )}
                    </span>

                    <span>Notificações</span>
                </button>

                <NavLink to="/settings">
                    <Settings size={24} />
                    <span>Configurações</span>
                </NavLink>

            </div>

            <button
                type="button"
                className="navbar-logout"
                onClick={logout}
            >
                <LogOut size={24} />
                <span>Sair</span>
            </button>
        
            {searchOpen && (
                <UserSearchModal
                    onClose={() => setSearchOpen(false)}
                />
            )}

            {notificationsOpen && (
                <NotificationsModal
                    requests={requests}
                    loading={loading}
                    error={error}
                    processingID={processingID}
                    onRespond={respondToRequest}
                    onClose={() => setNotificationsOpen(false)}
                />
            )}                

        </nav>
    );
}

export default Navbar;