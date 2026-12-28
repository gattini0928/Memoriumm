import { useState } from "react";
import { Link, useSearchParams } from "react-router-dom";
import {
    MailCheck,
    ShieldCheck,
    CheckCircle,
    AlertCircle,
    ArrowRight
} from "lucide-react";

import logo from "../assets/memoriumm-desktop.svg";
import "../styles/auth.css";
import "../styles/verifyEmail.css";

const API_URL = import.meta.env.VITE_API_URL;

function VerifyEmail() {

    const [searchParams] = useSearchParams();
    const token = searchParams.get("token");

    const [loading, setLoading] = useState(false);
    const [verified, setVerified] = useState(false);
    const [error, setError] = useState("");

    async function handleVerification() {

        if (!token || loading || verified) return;

        setLoading(true);
        setError("");

        try {
            const response = await fetch(
                `${API_URL}/users/auth/verify-email`,
                {
                    method: "POST",
                    headers: {
                        "Content-Type": "application/json"
                    },
                    body: JSON.stringify({ token })
                }
            );

            if (!response.ok) {
                const data = await response.json().catch(() => ({}));

                setError(
                    data.message || "Não foi possível confirmar seu e-mail."
                );

                return;
            }

            setVerified(true);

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

            <section className="auth-card verify-card">

                <div className={`verify-icon ${verified ? "verified" : ""}`}>
                    {verified
                        ? <CheckCircle size={40} />
                        : !token
                            ? <AlertCircle size={40} />
                            : <MailCheck size={40} />
                    }
                </div>

                <h1>
                    {verified
                        ? "E-mail confirmado!"
                        : !token
                            ? "Link inválido"
                            : "Confirme seu e-mail"
                    }
                </h1>

                <p className="verify-description">
                    {verified
                        ? "Sua conta está pronta! Agora você pode entrar no Memoriumm e começar a guardar suas memórias."
                        : !token
                            ? "O link de confirmação está incompleto. Verifique o e-mail recebido ou solicite um novo link."
                            : "Falta apenas um passo para começar sua jornada no Memoriumm. Confirme seu endereço de e-mail abaixo."
                    }
                </p>

                {error && (
                    <p className="message error" role="alert">
                        {error}
                    </p>
                )}

                {verified || !token ? (
                    <Link to="/login" className="submit-btn">
                        Ir para o login
                        <ArrowRight size={18} />
                    </Link>
                ) : (
                    <button
                        type="button"
                        className="submit-btn"
                        onClick={handleVerification}
                        disabled={loading}
                    >
                        <ShieldCheck size={18} />

                        {loading
                            ? "Confirmando..."
                            : "Confirmar meu e-mail"
                        }
                    </button>
                )}

                {!verified && token && (
                    <p className="auth-footer">
                        <Link to="/login">Voltar para o login</Link>
                    </p>
                )}

            </section>

        </main>
    );
}

export default VerifyEmail;