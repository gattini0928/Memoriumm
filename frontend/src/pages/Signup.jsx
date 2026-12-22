import { useState } from "react";
import {
    UserRound,
    Mail,
    AtSign,
    LockKeyhole,
    ShieldCheck,
    Globe,
    Eye,
    EyeOff,
    UserPlus,
    CheckCircle,
    Circle
} from "lucide-react";

import logo from "../assets/memoriumm-desktop.svg";
import "../styles/auth.css";

const API_URL = import.meta.env.VITE_API_URL;

function Signup() {

    const [password, setPassword] = useState("");
    const [confirmPassword, setConfirmPassword] = useState("");

    const [showPassword, setShowPassword] = useState(false);
    const [showConfirmPassword, setShowConfirmPassword] = useState(false);

    const [errors, setErrors] = useState({});
    const [error, setError] = useState("");
    const [success, setSuccess] = useState("");
    const [loading, setLoading] = useState(false);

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

        setErrors({});
        setError("");
        setSuccess("");

        const validationErrors = {};

        if (!rules.every(rule => rule.valid)) {
            validationErrors.password =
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

        const form = event.currentTarget;
        const formData = new FormData(form);

        const payload = {
            name: formData.get("name"),
            email: formData.get("email"),
            username: formData.get("username"),
            password: password,
            privacy: formData.get("privacy")
        };

        setLoading(true);

        try {
            const response = await fetch(
                `${API_URL}/users/auth/signup`,
                {
                    method: "POST",
                    headers: {
                        "Content-Type": "application/json"
                    },
                    body: JSON.stringify(payload)
                }
            );

            if (!response.ok) {
                const data = await response.json().catch(() => ({}));

                if (data.errors && Object.keys(data.errors).length > 0) {
                    setErrors(data.errors);
                } else {
                    setError(
                        data.message || "Erro ao criar conta."
                    );
                }

                return;
            }

            setSuccess("Conta criada com sucesso!");

            form.reset();
            setPassword("");
            setConfirmPassword("");
            setShowPassword(false);
            setShowConfirmPassword(false);

        } catch {
            setError("Não foi possível conectar ao servidor.");
        } finally {
            setLoading(false);
        }
    }

    return (
        <main className="auth-page">

            <a href="/">
                <img src={logo} className="logo" alt="Memoriumm" />
            </a>

            <section className="auth-card">

                <h1>Crie sua conta</h1>

                {error && (
                    <p className="message error" role="alert">
                        {error}
                    </p>
                )}

                {success && (
                    <p className="message success" role="status">
                        {success}
                    </p>
                )}

                <form onSubmit={handleSubmit}>

                    <div className="inputs-labels">
                        <label htmlFor="name">
                            <UserRound size={18} />
                            Nome completo
                        </label>

                        <input
                            id="name"
                            name="name"
                            type="text"
                            autoComplete="name"
                            placeholder="Seu nome"
                            aria-invalid={!!errors.name}
                            required
                        />

                        {fieldError("name")}
                    </div>

                    <div className="inputs-labels">
                        <label htmlFor="email">
                            <Mail size={18} />
                            E-mail
                        </label>

                        <input
                            id="email"
                            name="email"
                            type="email"
                            autoComplete="email"
                            placeholder="voce@email.com"
                            aria-invalid={!!errors.email}
                            required
                        />

                        {fieldError("email")}
                    </div>

                    <div className="inputs-labels">
                        <label htmlFor="username">
                            <AtSign size={18} />
                            Nome de usuário
                        </label>

                        <input
                            id="username"
                            name="username"
                            type="text"
                            autoComplete="username"
                            placeholder="username"
                            aria-invalid={!!errors.username}
                            required
                        />

                        {fieldError("username")}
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
                                autoComplete="new-password"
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
                                onClick={() => setShowPassword(!showPassword)}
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
                            Confirmar senha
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

                    <div className="inputs-labels">
                        <label htmlFor="privacy">
                            <Globe size={18} />
                            Privacidade
                        </label>

                        <select
                            id="privacy"
                            name="privacy"
                            defaultValue="PUBLIC"
                            aria-invalid={!!errors.privacy}
                        >
                            <option value="PUBLIC">Público</option>
                            <option value="PRIVATE">Privado</option>
                        </select>

                        {fieldError("privacy")}
                    </div>

                    <button
                        type="submit"
                        className="submit-btn"
                        disabled={loading}
                    >
                        <UserPlus size={18} />

                        {loading ? "Criando conta..." : "Criar conta"}
                    </button>

                </form>

                <p className="auth-footer">
                    Já possui uma conta? <a href="/login">Entrar</a>
                </p>

            </section>
        </main>
    );
}

export default Signup;