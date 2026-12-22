import logo from "../assets/memoriumm-desktop.svg";
import heroDesktop from "../assets/hero-desktop.png";
import heroMobile from "../assets/hero-mobile.png";
import "../styles/welcome.css";
import { UserPlus, LogIn } from "lucide-react";
import { Link } from "react-router-dom";

function Welcome() {
    return (
        <main className="welcome">
            <img src={logo} className="logo" alt="Memoriumm" />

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