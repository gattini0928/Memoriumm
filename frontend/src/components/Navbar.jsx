import { NavLink } from "react-router-dom";
import { useAuth } from "../contexts/AuthContext";

import {
    House,
    UserRound,
    Images,
    Bell,
    Settings,
    LogOut
} from "lucide-react";

import logo from "../assets/memoriumm-desktop.svg";
import "../styles/navbar.css";

function Navbar() {

    const { logout } = useAuth();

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

                <NavLink to="/profile">
                    <UserRound size={24} />
                    <span>Perfil</span>
                </NavLink>

                <NavLink to="/gallery">
                    <Images size={24} />
                    <span>Galeria</span>
                </NavLink>

                <NavLink to="/notifications">
                    <Bell size={24} />
                    <span>Notificações</span>
                </NavLink>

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

        </nav>
    );
}

export default Navbar;