import { useState } from "react";
import { Link } from "react-router-dom";
import { MailCheck, ArrowRight, RefreshCw } from "lucide-react";
import logo from "../assets/memoriumm-desktop.svg";
import "../styles/auth.css";
import "../styles/emailSended.css";

const API_URL = import.meta.env.VITE_API_URL;

const messages = {
    verification: {
        title: "Confirme seu e-mail",
        description: "Enviamos uma solicitação de confirmação para o seu e-mail. Abra a mensagem e confirme sua conta.",
        destination: "/login",
        button: "Ir para o login"
    },
    reset: {
        title: "Recupere sua senha",
        description: "Se existir uma conta elegível com esse e-mail, você receberá um link para redefinir sua senha.",
        destination: "/login",
        button: "Voltar ao login"
    },
    deletion: {
        title: "Confirme a exclusão",
        description: "Confira seu e-mail e siga as instruções para confirmar a exclusão da sua conta.",
        destination: "/settings",
        button: "Voltar às configurações"
    }
};

export default function EmailSended({ type = "verification", email }) {
    const content = messages[type];
    const [loading, setLoading] = useState(false);
    const [message, setMessage] = useState("");
    const [error, setError] = useState("");
    const [resent, setResent] = useState(false);

    async function resend() {
        if (loading || resent || !email || type !== "verification") return;
        setLoading(true);
        setError("");
        setMessage("");
        try {
            const response = await fetch(`${API_URL}/users/auth/resend-verification`, {
                method: "POST",
                headers: { "Content-Type": "application/json" },
                body: JSON.stringify({ email })
            });
            if (!response.ok) {
                const data = await response.json().catch(() => ({}));
                setError(data.message || "Não foi possível reenviar o e-mail.");
                return;
            }
            setResent(true);
            setMessage("Solicitação de reenvio realizada. Confira sua caixa de entrada.");
        } catch {
            setError("Não foi possível conectar ao servidor.");
        } finally {
            setLoading(false);
        }
    }

    return (
        <main className="auth-page">
            <Link to="/">
                <img src={logo} className="logo" alt="Memoriumm" />
            </Link>
            <section className="auth-card email-sended">
                <div className="email-sended-icon"><MailCheck size={42} /></div>
                <h1>{content.title}</h1>
                <p className="email-sended-description">{content.description}</p>
                {email && <p className="email-sended-address">{email}</p>}
                <p className="email-sended-hint">Não encontrou a mensagem? Confira também a pasta de spam.</p>
                {error && <p className="message error" role="alert">{error}</p>}
                {message && <p className="message success" role="status">{message}</p>}
                <Link className="submit-btn" to={content.destination}>
                    {content.button}<ArrowRight size={18} />
                </Link>
                {type === "verification" && email && (
                    <button type="button" className="email-resend-btn" onClick={resend} disabled={loading || resent}>
                        <RefreshCw size={16} />
                        {loading ? "Reenviando..." : resent ? "Reenvio solicitado" : "Reenviar e-mail"}
                    </button>
                )}
            </section>
        </main>
    );
}
