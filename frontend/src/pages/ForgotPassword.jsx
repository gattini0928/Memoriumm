import { useState } from "react";
import { Link } from "react-router-dom";
import { Mail, Send, KeyRound } from "lucide-react";

import logo from "../assets/memoriumm-desktop.svg";
import EmailSended from "../components/EmailSended";
import "../styles/auth.css";
import "../styles/passwordRecovery.css";

const API_URL = import.meta.env.VITE_API_URL;

function ForgotPassword() {

    const [email, setEmail] = useState("");
    const [error, setError] = useState("");
    const [loading, setLoading] = useState(false);
    const [emailSent, setEmailSent] = useState(false);

    async function handleSubmit(event) {
        event.preventDefault();

        if (loading) return;

        setError("");
        setLoading(true);

        try {
            const response = await fetch(
                `${API_URL}/users/auth/forgot-password`,
                {
                    method: "POST",
                    headers: {
                        "Content-Type": "application/json"
                    },
                    body: JSON.stringify({
                        email: email.trim()
                    })
                }
            );

            if (!response.ok) {
                const data = await response.json().catch(() => ({}));

                setError(
                    data.errors?.email ||
                    data.message ||
                    "Não foi possível solicitar a recuperação."
                );

                return;
            }

            setEmailSent(true);

        } catch {
            setError("Não foi possível conectar ao servidor.");
        } finally {
            setLoading(false);
        }
    }

    if (emailSent) {
        return (
            <EmailSended
                type="reset"
                email={email.trim()}
            />
        );
    }

    return (
        <main className="auth-page">

            <Link to="/">
                <img src={logo} className="logo" alt="Memoriumm" />
            </Link>

            <section className="auth-card recovery-card">

                <div className="recovery-icon">
                    <KeyRound size={36} />
                </div>

                <h1>Esqueceu sua senha?</h1>

                <p className="recovery-description">
                    Não se preocupe. Informe o endereço de e-mail
                    associado à sua conta para solicitar um link
                    de recuperação.
                </p>

                {error && (
                    <p className="message error" role="alert">
                        {error}
                    </p>
                )}

                <form onSubmit={handleSubmit}>

                    <div className="inputs-labels">
                        <label htmlFor="email">
                            <Mail size={18} />
                            E-mail cadastrado
                        </label>

                        <input
                            id="email"
                            name="email"
                            type="email"
                            autoComplete="email"
                            placeholder="voce@email.com"
                            value={email}
                            onChange={event =>
                                setEmail(event.target.value)
                            }
                            disabled={loading}
                            required
                        />
                    </div>

                    <button
                        type="submit"
                        className="submit-btn"
                        disabled={loading}
                    >
                        <Send size={18} />

                        {loading
                            ? "Enviando..."
                            : "Recuperar minha senha"}
                    </button>

                </form>

                <p className="auth-footer">
                    Lembrou sua senha?{" "}
                    <Link to="/login">Entrar</Link>
                </p>

            </section>
        </main>
    );
}

export default ForgotPassword;