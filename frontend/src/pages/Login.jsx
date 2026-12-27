import { useState } from "react";
import {
    Mail,
    LockKeyhole,
    Eye,
    EyeOff,
    LogIn
} from "lucide-react";
import { Link, useNavigate } from "react-router-dom";

import logo from "../assets/memoriumm-desktop.svg";
import "../styles/auth.css";
import { useAuth } from "../contexts/AuthContext";

const API_URL = import.meta.env.VITE_API_URL;

function Login() {

    const { login } = useAuth();

    const navigate = useNavigate();

    const [password, setPassword] = useState("");
    const [showPassword, setShowPassword] = useState(false);

    const [errors, setErrors] = useState({});
    const [error, setError] = useState("");
    const [loading, setLoading] = useState(false);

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

            navigate("/profile", {
                replace: true
            });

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

            <section className="auth-card">

                <h1>Entrar</h1>

                {error && (
                    <p className="message error" role="alert">
                        {error}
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

                </form>

                <p className="auth-footer">
                    Ainda não possui uma conta?{" "}
                    <Link to="/signup">Criar Conta</Link>
                </p>

                <p className="auth-footer">
                    <Link to="/forgot-password">Esqueci minha senha{" "}</Link>
                </p>

            </section>
        </main>
    );
}

export default Login;