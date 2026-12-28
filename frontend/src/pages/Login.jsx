import { useState } from "react";
import {
    Mail,
    LockKeyhole,
    Eye,
    EyeOff,
    LogIn,
    MailWarning,
    Send
} from "lucide-react";
import { Link, useNavigate, useLocation } from "react-router-dom";

import logo from "../assets/memoriumm-desktop.svg";
import "../styles/auth.css";
import { useAuth } from "../contexts/AuthContext";
import EmailSended from "../components/EmailSended";

const API_URL = import.meta.env.VITE_API_URL;

function getReturnDestination(from) {

    const pathname = from?.pathname;
    const search = from?.search ?? "";
    const hash = from?.hash ?? "";

    if (
        typeof pathname !== "string" ||
        !pathname.startsWith("/") ||
        pathname.startsWith("//") ||
        pathname.includes("\\") ||
        typeof search !== "string" ||
        (search !== "" && !search.startsWith("?")) ||
        typeof hash !== "string" ||
        (hash !== "" && !hash.startsWith("#"))
    ) {
        return "/feed";
    }

    try {
        const destination = new URL(
            pathname + search + hash,
            window.location.origin
        );

        if (
            destination.origin !== window.location.origin ||
            destination.pathname.startsWith("//") ||
            /^\/login\/?$/i.test(destination.pathname)
        ) {
            return "/feed";
        }

        return {
            pathname: destination.pathname,
            search: destination.search,
            hash: destination.hash
        };

    } catch {
        return "/feed";
    }
}

function isDeletionDestination(destination) {
    if (typeof destination !== "object" || destination === null) {
        return false;
    }

    try {
        return /^\/delete-account\/?$/i.test(
            decodeURIComponent(destination.pathname)
        );
    } catch {
        return false;
    }
}

function getLoginDestination(destination, continueDeletion) {
    if (isDeletionDestination(destination) && !continueDeletion) {
        return "/feed";
    }

    return destination;
}

function Login() {

    const { login } = useAuth();
    const navigate = useNavigate();
    const location = useLocation();

    const accountDeleted =
        new URLSearchParams(location.search).get("accountDeleted") === "1";

    const destination = accountDeleted
        ? "/feed"
        : getReturnDestination(location.state?.from);

    const pendingDeletion = isDeletionDestination(destination);

    const success = accountDeleted
        ? "Sua conta foi excluída com sucesso."
        : location.state?.success;

    const [password, setPassword] = useState("");
    const [showPassword, setShowPassword] = useState(false);

    const [errors, setErrors] = useState({});
    const [error, setError] = useState("");
    const [loading, setLoading] = useState(false);

    const [emailNotVerified, setEmailNotVerified] = useState(false);
    const [verificationEmail, setVerificationEmail] = useState("");
    const [resending, setResending] = useState(false);
    const [resendError, setResendError] = useState("");
    const [emailSent, setEmailSent] = useState(false);

    function fieldError(field) {
        return errors[field] && (
            <span className="field-error" role="alert">
                {errors[field]}
            </span>
        );
    }

    async function handleSubmit(event) {
        event.preventDefault();

        if (loading) return;

        const continueDeletion =
            event.nativeEvent.submitter?.value === "continue-deletion";

        const loginDestination = getLoginDestination(
            destination,
            continueDeletion
        );

        setErrors({});
        setError("");
        setEmailNotVerified(false);
        setResendError("");

        const formData = new FormData(event.currentTarget);

        const payload = {
            login: formData.get("login"),
            password: password
        };

        setLoading(true);

        try {
            const response = await fetch(
                `${API_URL}/users/auth/login`,
                {
                    method: "POST",
                    headers: {
                        "Content-Type": "application/json"
                    },
                    body: JSON.stringify(payload)
                }
            );

            const data = await response.json().catch(() => ({}));

            if (!response.ok) {

                if (response.status === 401) {
                    setError("Credenciais inválidas.");
                } else if (response.status === 403) {
                    setEmailNotVerified(true);
                    setVerificationEmail(
                        payload.login.includes("@")
                            ? payload.login
                            : ""
                    );
                    setPassword("");
                } else if (
                    data.errors &&
                    Object.keys(data.errors).length > 0
                ) {
                    setErrors(data.errors);
                } else {
                    setError(
                        data.message || "Erro ao fazer login."
                    );
                }

                return;
            }

            if (!data.accessToken) {
                setError("Token de autenticação não recebido.");
                return;
            }

            login(data.accessToken);

            navigate(loginDestination, {
                replace: true,
                state: null
            });

        } catch {
            setError("Não foi possível conectar ao servidor.");
        } finally {
            setLoading(false);
        }
    }

    async function handleResendVerification(event) {
        event.preventDefault();

        if (resending) return;

        setResending(true);
        setResendError("");

        try {
            const response = await fetch(
                `${API_URL}/users/auth/resend-verification`,
                {
                    method: "POST",
                    headers: {
                        "Content-Type": "application/json"
                    },
                    body: JSON.stringify({
                        email: verificationEmail.trim()
                    })
                }
            );

            if (!response.ok) {
                const data = await response.json().catch(() => ({}));

                setResendError(
                    data.errors?.email ||
                    data.message ||
                    "Não foi possível reenviar o e-mail."
                );

                return;
            }

            setEmailSent(true);

        } catch {
            setResendError("Não foi possível conectar ao servidor.");
        } finally {
            setResending(false);
        }
    }

    if (emailSent) {
        return (
            <EmailSended
                type="verification"
                email={verificationEmail.trim()}
            />
        );
    }

    return (
        <main className="auth-page">

            <Link to="/">
                <img src={logo} className="logo" alt="Memoriumm" />
            </Link>

            <section className="auth-card">

                <h1>Entrar</h1>

                {typeof success === "string" && !error && !emailNotVerified && (
                    <p className="message success" role="status">
                        {success}
                    </p>
                )}

                {error && (
                    <p className="message error" role="alert">
                        {error}
                    </p>
                )}

                {emailNotVerified ? (
                    <div className="unverified-email">

                        <div className="unverified-icon">
                            <MailWarning size={36} />
                        </div>

                        <h2>E-mail não confirmado</h2>

                        <p className="unverified-description">
                            Você precisa confirmar seu endereço de e-mail
                            antes de entrar no Memoriumm.
                            Informe seu e-mail para solicitar um novo link.
                        </p>

                        {resendError && (
                            <p className="message error" role="alert">
                                {resendError}
                            </p>
                        )}

                        <form onSubmit={handleResendVerification}>

                            <div className="inputs-labels">
                                <label htmlFor="verificationEmail">
                                    <Mail size={18} />
                                    E-mail cadastrado
                                </label>

                                <input
                                    id="verificationEmail"
                                    type="email"
                                    autoComplete="email"
                                    placeholder="voce@email.com"
                                    value={verificationEmail}
                                    onChange={event =>
                                        setVerificationEmail(event.target.value)
                                    }
                                    disabled={resending}
                                    required
                                />
                            </div>

                            <button
                                type="submit"
                                className="submit-btn"
                                disabled={resending}
                            >
                                <Send size={18} />

                                {resending
                                    ? "Reenviando..."
                                    : "Reenviar confirmação"}
                            </button>

                        </form>

                        <button
                            type="button"
                            className="back-to-login"
                            disabled={resending}
                            onClick={() => {
                                setEmailNotVerified(false);
                                setResendError("");
                            }}
                        >
                            Voltar para o login
                        </button>

                    </div>
                ) : (
                    <>

                        {pendingDeletion && (
                            <p className="deletion-login-notice" role="status">
                                Entre para confirmar a exclusão ou acessar sua conta normalmente.
                            </p>
                        )}

                        <form onSubmit={handleSubmit}>

                            <div className="inputs-labels">
                                <label htmlFor="login">
                                    <Mail size={18} />
                                    E-mail ou nome de usuário
                                </label>

                                <input
                                    id="login"
                                    name="login"
                                    type="text"
                                    autoComplete="username"
                                    placeholder="E-mail ou username"
                                    aria-invalid={!!errors.login}
                                    required
                                />

                                {fieldError("login")}
                            </div>

                            <div className="inputs-labels">
                                <label htmlFor="password">
                                    <LockKeyhole size={18} />
                                    Senha
                                </label>

                                <div className="password-wrapper">
                                    <input
                                        id="password"
                                        name="password"
                                        type={showPassword ? "text" : "password"}
                                        autoComplete="current-password"
                                        value={password}
                                        onChange={event =>
                                            setPassword(event.target.value)
                                        }
                                        aria-invalid={!!errors.password}
                                        required
                                    />

                                    <button
                                        type="button"
                                        className="password-toggle"
                                        onClick={() =>
                                            setShowPassword(!showPassword)
                                        }
                                        aria-label={showPassword
                                            ? "Ocultar senha"
                                            : "Mostrar senha"}
                                    >
                                        {showPassword
                                            ? <EyeOff size={20} />
                                            : <Eye size={20} />}
                                    </button>
                                </div>

                                {fieldError("password")}
                            </div>

                            <button
                                type="submit"
                                className="submit-btn"
                                disabled={loading}
                            >
                                <LogIn size={18} />

                                {loading ? "Entrando..." : "Entrar"}
                            </button>

                            {pendingDeletion && (
                                <button
                                    type="submit"
                                    name="loginIntent"
                                    value="continue-deletion"
                                    className="back-to-login"
                                    disabled={loading}
                                >
                                    Entrar e continuar exclusão
                                </button>
                            )}

                        </form>

                        <p className="auth-footer">
                            Ainda não possui uma conta?{" "}
                            <Link to="/signup">Criar Conta</Link>
                        </p>

                        <p className="auth-footer">
                            <Link to="/forgot-password">
                                Esqueci minha senha
                            </Link>
                        </p>

                    </>
                )}

            </section>
        </main>
    );
}

export default Login;