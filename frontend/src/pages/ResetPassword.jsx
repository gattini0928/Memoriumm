import { useState } from "react";
import { Link, useSearchParams } from "react-router-dom";
import {
    LockKeyhole,
    ShieldCheck,
    Eye,
    EyeOff,
    CheckCircle,
    Circle,
    AlertCircle,
    ArrowRight
} from "lucide-react";

import logo from "../assets/memoriumm-desktop.svg";
import "../styles/auth.css";
import "../styles/passwordRecovery.css";

const API_URL = import.meta.env.VITE_API_URL;

function ResetPassword() {

    const [searchParams] = useSearchParams();
    const token = searchParams.get("token");

    const [password, setPassword] = useState("");
    const [confirmPassword, setConfirmPassword] = useState("");

    const [showPassword, setShowPassword] = useState(false);
    const [showConfirmPassword, setShowConfirmPassword] = useState(false);

    const [errors, setErrors] = useState({});
    const [error, setError] = useState("");
    const [loading, setLoading] = useState(false);
    const [success, setSuccess] = useState(false);

    const rules = [
        {
            label: "No mínimo 8 caracteres",
            valid: password.length >= 8
        },
        {
            label: "Uma letra maiúscula",
            valid: /\p{Uppercase}/u.test(password)
        },
        {
            label: "Uma letra minúscula",
            valid: /\p{Lowercase}/u.test(password)
        },
        {
            label: "Um número",
            valid: /\p{Nd}/u.test(password)
        },
        {
            label: "Um caractere especial",
            valid: /[^\p{L}\p{Nd}\s]/u.test(password)
        }
    ];

    const completedRules = rules.filter(rule => rule.valid).length;

    function fieldError(field) {
        return errors[field] && (
            <span className="field-error" role="alert">
                {errors[field]}
            </span>
        );
    }

    async function handleSubmit(event) {
        event.preventDefault();

        if (!token || loading || success) return;

        setErrors({});
        setError("");

        const validationErrors = {};

        if (!rules.every(rule => rule.valid)) {
            validationErrors.newPassword =
                "A senha não atende a todos os requisitos.";
        }

        if (password !== confirmPassword) {
            validationErrors.confirmPassword =
                "As senhas não coincidem.";
        }

        if (Object.keys(validationErrors).length > 0) {
            setErrors(validationErrors);
            return;
        }

        setLoading(true);

        try {
            const response = await fetch(
                `${API_URL}/users/auth/reset-password`,
                {
                    method: "POST",
                    headers: {
                        "Content-Type": "application/json"
                    },
                    body: JSON.stringify({
                        token,
                        newPassword: password
                    })
                }
            );

            if (!response.ok) {
                const data = await response.json().catch(() => ({}));

                if (data.errors && Object.keys(data.errors).length > 0) {
                    setErrors(data.errors);

                    if (data.errors.token) {
                        setError(data.errors.token);
                    }
                } else {
                    setError(
                        data.message || "Não foi possível redefinir a senha."
                    );
                }

                return;
            }

            setPassword("");
            setConfirmPassword("");
            setSuccess(true);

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

            <section className="auth-card recovery-card">

                <div className={`recovery-icon ${success ? "completed" : ""}`}>
                    {success
                        ? <CheckCircle size={36} />
                        : !token
                            ? <AlertCircle size={36} />
                            : <LockKeyhole size={36} />
                    }
                </div>

                <h1>
                    {success
                        ? "Senha redefinida!"
                        : !token
                            ? "Link inválido"
                            : "Crie uma nova senha"
                    }
                </h1>

                <p className="recovery-description">
                    {success
                        ? "Sua senha foi alterada com sucesso. Agora você pode acessar novamente sua conta no Memoriumm."
                        : !token
                            ? "O link de recuperação está incompleto. Solicite um novo link para continuar."
                            : "Escolha uma nova senha segura para proteger sua conta e suas memórias."
                    }
                </p>

                {error && (
                    <p className="message error" role="alert">
                        {error}
                    </p>
                )}

                {success ? (

                    <Link to="/login" className="submit-btn">
                        Ir para o login
                        <ArrowRight size={18} />
                    </Link>

                ) : !token ? (

                    <Link to="/forgot-password" className="submit-btn">
                        Solicitar novo link
                        <ArrowRight size={18} />
                    </Link>

                ) : (

                    <>

                        <form onSubmit={handleSubmit}>

                            <div className="inputs-labels">
                                <label htmlFor="password">
                                    <LockKeyhole size={18} />
                                    Nova senha
                                </label>

                                <div className="password-wrapper">
                                    <input
                                        id="password"
                                        name="newPassword"
                                        type={showPassword ? "text" : "password"}
                                        autoComplete="new-password"
                                        value={password}
                                        onChange={event =>
                                            setPassword(event.target.value)
                                        }
                                        aria-invalid={!!errors.newPassword}
                                        disabled={loading}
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

                                {fieldError("newPassword")}

                                <div className="password-rules">

                                    <div className="rules-header">
                                        <span>Requisitos da senha</span>
                                        <span>{completedRules}/5</span>
                                    </div>

                                    <div className="rules-progress">
                                        <div
                                            className="rules-progress-fill"
                                            style={{
                                                width: `${completedRules * 20}%`
                                            }}
                                        />
                                    </div>

                                    {rules.map(rule => (
                                        <div
                                            key={rule.label}
                                            className={`rule ${rule.valid ? "valid" : ""}`}
                                        >
                                            {rule.valid
                                                ? <CheckCircle size={16} />
                                                : <Circle size={16} />}
                                            <span>{rule.label}</span>
                                        </div>
                                    ))}

                                </div>
                            </div>

                            <div className="inputs-labels">
                                <label htmlFor="confirmPassword">
                                    <ShieldCheck size={18} />
                                    Confirmar nova senha
                                </label>

                                <div className="password-wrapper">
                                    <input
                                        id="confirmPassword"
                                        name="confirmPassword"
                                        type={showConfirmPassword ? "text" : "password"}
                                        autoComplete="new-password"
                                        value={confirmPassword}
                                        onChange={event =>
                                            setConfirmPassword(event.target.value)
                                        }
                                        aria-invalid={!!errors.confirmPassword}
                                        disabled={loading}
                                        required
                                    />

                                    <button
                                        type="button"
                                        className="password-toggle"
                                        onClick={() =>
                                            setShowConfirmPassword(!showConfirmPassword)
                                        }
                                        aria-label={showConfirmPassword
                                            ? "Ocultar confirmação de senha"
                                            : "Mostrar confirmação de senha"}
                                    >
                                        {showConfirmPassword
                                            ? <EyeOff size={20} />
                                            : <Eye size={20} />}
                                    </button>
                                </div>

                                {fieldError("confirmPassword")}
                            </div>

                            <button
                                type="submit"
                                className="submit-btn"
                                disabled={loading}
                            >
                                <ShieldCheck size={18} />

                                {loading
                                    ? "Redefinindo..."
                                    : "Redefinir minha senha"}
                            </button>

                        </form>

                        <p className="auth-footer">
                            Problemas com o link?{" "}
                            <Link to="/forgot-password">
                                Solicitar outro
                            </Link>
                        </p>

                    </>

                )}

            </section>
        </main>
    );
}

export default ResetPassword;