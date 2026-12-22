import logo from "../assets/memoriumm-desktop.svg";
import heroDesktop from "../assets/hero-desktop.png";
import heroMobile from "../assets/hero-mobile.png";
import "../styles/welcome.css";
import { UserPlus, LogIn } from "lucide-react";
import { useEffect, useState } from "react";
import { Link, useLocation, useNavigate } from "react-router-dom";
import { CheckCircle, X } from "lucide-react";

function Welcome() {
    const location = useLocation();
    const navigate = useNavigate();

    const [success, setSuccess] = useState(
        location.state?.success || ""
    );

    useEffect(() => {
        if (location.state?.success) {
            navigate(location.pathname, {
                replace: true,
                state: null
            });
        }
    }, [location, navigate]);
    return (
        <main className="welcome">
            <img src={logo} className="logo" alt="Memoriumm" />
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

            <section className="hero">
                <picture>
                    <source media="(min-width: 768px)" srcSet={heroDesktop} />
                    <img
                        src={heroMobile}
                        className="hero-img"
                        alt="Paisagem de outono"
                    />
                </picture>

                <div className="texts-btns">
                    <div className="texts">
                        <span className="slogan">Preserve o que importa</span>

                        <h1 className="title">
                            Cada folha de outono conta uma história...
                        </h1>

                        <p className="description">
                            Um lugar para guardar momentos, compartilhar
                            histórias e eternizar memórias.
                        </p>
                    </div>

                    <div className="auth-btns">
                        <Link to="/signup" className="btn signup">
                            <UserPlus size={18} />
                            Criar Conta
                        </Link>

                        <a href="/login" className="btn login">
                            <LogIn size={18} />
                            Entrar
                        </a>
                    </div>
                </div>
            </section>
        </main>
    );
}

export default Welcome;