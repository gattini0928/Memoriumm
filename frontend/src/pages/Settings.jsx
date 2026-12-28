import { useState } from "react";
import {
    ShieldCheck,
    LockKeyhole,
    KeyRound,
    Eye,
    EyeOff,
    CheckCircle,
    Circle,
    AlertCircle,
    Trash2,
    X
} from "lucide-react";

import { useAuth } from "../contexts/AuthContext";
import logo from "../assets/memoriumm-desktop.svg";
import "../styles/settings.css";

const API_URL = import.meta.env.VITE_API_URL;
const EMPTY_PASSWORDS = {
    currentPassword: "",
    newPassword: "",
    confirmPassword: ""
};

function PasswordField({ name, label, value, onChange, autoComplete, visible, onToggle, disabled, error, descriptionId }) {
    const errorId = `${name}-error`;
    const describedBy = [descriptionId, error ? errorId : null].filter(Boolean).join(" ");

    return (
        <div className="settings-field">
            <label htmlFor={name}>
                <LockKeyhole size={17} aria-hidden="true" />
                {label}
            </label>

            <div className="settings-password-wrapper">
                <input
                    id={name}
                    name={name}
                    type={visible ? "text" : "password"}
                    value={value}
                    onChange={event => onChange(event.target.value)}
                    autoComplete={autoComplete}
                    disabled={disabled}
                    aria-invalid={!!error}
                    aria-describedby={describedBy || undefined}
                    required
                />

                <button
                    type="button"
                    className="settings-password-toggle"
                    onClick={onToggle}
                    disabled={disabled}
                    aria-label={`${visible ? "Ocultar" : "Mostrar"} ${label.toLowerCase()}`}
                >
                    {visible ? <EyeOff size={20} /> : <Eye size={20} />}
                </button>
            </div>

            {error && (
                <span className="settings-field-error" id={errorId} role="alert">
                    {error}
                </span>
            )}
        </div>
    );
}

function Settings() {
    const { token, logout } = useAuth();

    const [passwords, setPasswords] = useState(EMPTY_PASSWORDS);
    const [visiblePasswords, setVisiblePasswords] = useState({});
    const [errors, setErrors] = useState({});
    const [error, setError] = useState("");
    const [success, setSuccess] = useState("");
    const [saving, setSaving] = useState(false);
    const [logoutPending, setLogoutPending] = useState(false);

    const [deletionPassword, setDeletionPassword] = useState("");
    const [deletionPasswordVisible, setDeletionPasswordVisible] = useState(false);
    const [deletionSaving, setDeletionSaving] = useState(false);
    const [deletionError, setDeletionError] = useState("");
    const [deletionFieldError, setDeletionFieldError] = useState("");
    const [deletionSuccess, setDeletionSuccess] = useState("");

    const busy = saving || deletionSaving || logoutPending;

    const { currentPassword, newPassword, confirmPassword } = passwords;

    const rules = [
        {
            label: "No mínimo 8 caracteres",
            valid: newPassword.length >= 8
        },
        {
            label: "Uma letra maiúscula",
            valid: /\p{Lu}/u.test(newPassword)
        },
        {
            label: "Uma letra minúscula",
            valid: /\p{Ll}/u.test(newPassword)
        },
        {
            label: "Um número",
            valid: /\p{Nd}/u.test(newPassword)
        },
        {
            label: "Um caractere especial",
            valid: /[^\p{L}\p{Nd}\s]/u.test(newPassword)
        }
    ];

    const completedRules = rules.filter(rule => rule.valid).length;
    const passwordsMatch = confirmPassword.length > 0 && newPassword === confirmPassword;

    function changePassword(field, value) {
        setPasswords(previous => ({ ...previous, [field]: value }));
        setErrors(previous => ({
            ...previous,
            [field]: undefined,
            ...(field === "newPassword" ? { confirmPassword: undefined } : {})
        }));
        setError("");
        setSuccess("");
    }

    function toggleVisibility(field) {
        setVisiblePasswords(previous => ({ ...previous, [field]: !previous[field] }));
    }

    async function handleSubmit(event) {
        event.preventDefault();
        if (busy) return;

        setErrors({});
        setError("");
        setSuccess("");

        if (newPassword !== confirmPassword) {
            setErrors({ confirmPassword: "As senhas não coincidem." });
            return;
        }

        setSaving(true);

        try {
            const response = await fetch(`${API_URL}/users/me/password`, {
                method: "PUT",
                headers: {
                    Authorization: `Bearer ${token}`,
                    "Content-Type": "application/json"
                },
                body: JSON.stringify({ currentPassword, newPassword })
            });

            if (response.status === 401) {
                logout();
                return;
            }

            if (response.status === 204) {
                setPasswords(EMPTY_PASSWORDS);
                setVisiblePasswords({});
                setSuccess("Senha alterada com sucesso! Redirecionando para o login...");
                setDeletionPassword("");
                setDeletionPasswordVisible(false);
                setDeletionSuccess("");
                setDeletionError("");
                setDeletionFieldError("");
                setLogoutPending(true);

                setTimeout(() => {
                    logout();
                }, 3000);

                return;
            }

            const data = await response.json().catch(() => ({}));
            const fieldErrors = data?.errors;

            if (fieldErrors && typeof fieldErrors === "object" && !Array.isArray(fieldErrors)) {
                const knownErrors = {};

                for (const field of ["currentPassword", "newPassword"]) {
                    if (typeof fieldErrors[field] === "string") {
                        knownErrors[field] = fieldErrors[field];
                    }
                }

                if (Object.keys(knownErrors).length > 0) {
                    setErrors(knownErrors);
                    return;
                }
            }

            setError(
                data?.message ||
                (response.status === 403
                    ? "Você não tem permissão para realizar esta operação."
                    : "Não foi possível alterar a senha.")
            );
        } catch {
            setError("Não foi possível conectar ao servidor.");
        } finally {
            setSaving(false);
        }
    }

    async function requestAccountDeletion(event) {

        event.preventDefault();

        if (busy) return;

        setDeletionError("");
        setDeletionFieldError("");
        setDeletionSuccess("");

        if (!deletionPassword) {
            setDeletionFieldError("Informe sua senha atual.");
            return;
        }

        setDeletionSaving(true);

        try {

            const response = await fetch(`${API_URL}/users/me/deletion/request`, {
                method: "POST",
                headers: {
                    Authorization: `Bearer ${token}`,
                    "Content-Type": "application/json"
                },
                body: JSON.stringify({
                    currentPassword: deletionPassword
                })
            });

            if (response.status === 401) {
                logout();
                return;
            }

            if (response.status === 204) {
                setDeletionPassword("");
                setDeletionPasswordVisible(false);
                setDeletionSuccess(
                    "Solicitação recebida! Confira seu e-mail para confirmar a exclusão da conta."
                );
                return;
            }

            const data = await response.json().catch(() => ({}));

            if (typeof data?.errors?.currentPassword === "string") {
                setDeletionFieldError(data.errors.currentPassword);
                return;
            }

            setDeletionError(
                data?.message ||
                (response.status === 403
                    ? "Você não tem permissão para realizar esta operação."
                    : "Não foi possível solicitar a exclusão da conta.")
            );

        } catch {

            setDeletionError("Não foi possível conectar ao servidor.");

        } finally {

            setDeletionSaving(false);
        }
    }

    function passwordField(name, label, autoComplete, descriptionId) {
        return (
            <PasswordField
                name={name}
                label={label}
                value={passwords[name]}
                onChange={value => changePassword(name, value)}
                autoComplete={autoComplete}
                visible={!!visiblePasswords[name]}
                onToggle={() => toggleVisibility(name)}
                disabled={busy}
                error={errors[name]}
                descriptionId={descriptionId}
            />
        );
    }

    return (
        <main className="settings-page">
            <img src={logo} className="settings-logo" alt="Memoriumm" />

            <div className="settings-container">
                <header className="settings-heading">
                    <h1>Configurações</h1>
                </header>

                {success && (
                    <div className="settings-notice settings-success" role="status">
                        <CheckCircle size={20} aria-hidden="true" />
                        <span>{success}</span>
                        <button
                            type="button"
                            aria-label="Fechar mensagem"
                            onClick={() => setSuccess("")}
                        >
                            <X size={19} />
                        </button>
                    </div>
                )}

                <section className="settings-card" aria-labelledby="password-title">
                    <header className="settings-card-header">
                        <div className="settings-card-icon">
                            <ShieldCheck size={27} aria-hidden="true" />
                        </div>
                        <h2 id="password-title">Trocar senha</h2>
                    </header>

                    {error && (
                        <div className="settings-notice settings-error" role="alert">
                            <AlertCircle size={20} aria-hidden="true" />
                            <span>{error}</span>
                        </div>
                    )}

                    <form className="settings-form" onSubmit={handleSubmit}>
                        {passwordField("currentPassword", "Senha atual", "current-password")}
                        {passwordField("newPassword", "Nova senha", "new-password", "settings-password-rules")}

                        <div className="settings-rules" id="settings-password-rules">
                            <div className="settings-rules-heading">
                                <strong>Requisitos da senha</strong>
                                <span>{completedRules}/{rules.length}</span>
                            </div>

                            <div className="settings-rules-progress" aria-hidden="true">
                                {rules.map((rule, index) => (
                                    <span
                                        key={rule.label}
                                        className={index < completedRules ? "complete" : ""}
                                    />
                                ))}
                            </div>

                            <ul>
                                {rules.map(rule => (
                                    <li key={rule.label} className={rule.valid ? "valid" : ""}>
                                        {rule.valid
                                            ? <CheckCircle size={15} aria-hidden="true" />
                                            : <Circle size={15} aria-hidden="true" />}
                                        <span>{rule.label}</span>
                                        <span className="settings-visually-hidden">
                                            {rule.valid ? " — cumprido" : " — não cumprido"}
                                        </span>
                                    </li>
                                ))}
                            </ul>
                        </div>

                        {passwordField("confirmPassword", "Confirmar nova senha", "new-password")}

                        {confirmPassword && !errors.confirmPassword && (
                            <p className={`settings-match ${passwordsMatch ? "valid" : "invalid"}`}>
                                {passwordsMatch
                                    ? <CheckCircle size={15} aria-hidden="true" />
                                    : <AlertCircle size={15} aria-hidden="true" />}
                                {passwordsMatch ? "As senhas coincidem." : "As senhas não coincidem."}
                            </p>
                        )}

                        <button className="settings-submit" type="submit" disabled={busy}>
                            <KeyRound size={18} aria-hidden="true" />
                            {logoutPending ? "Redirecionando..." : saving ? "Salvando..." : "Alterar senha"}
                        </button>
                    </form>
                </section>

                <section
                    className="settings-card settings-danger-card"
                    aria-labelledby="deletion-title"
                >
                    <header className="settings-card-header">
                        <div className="settings-card-icon settings-danger-icon">
                            <Trash2 size={25} aria-hidden="true" />
                        </div>
                        <h2 id="deletion-title">Excluir conta</h2>
                    </header>

                    <p className="settings-deletion-description" id="deletion-description">
                        A exclusão definitiva remove sua conta, suas memórias e os dados
                        relacionados. Para sua segurança, confirme sua senha e solicite
                        um link de confirmação por e-mail, válido por 15 minutos.
                    </p>

                    {deletionError && (
                        <div className="settings-notice settings-error" role="alert">
                            <AlertCircle size={20} aria-hidden="true" />
                            <span>{deletionError}</span>
                        </div>
                    )}

                    {deletionSuccess && (
                        <div className="settings-notice settings-success" role="status">
                            <CheckCircle size={20} aria-hidden="true" />
                            <span>{deletionSuccess}</span>
                            <button
                                type="button"
                                aria-label="Fechar mensagem"
                                onClick={() => setDeletionSuccess("")}
                            >
                                <X size={19} />
                            </button>
                        </div>
                    )}

                    <form className="settings-form" onSubmit={requestAccountDeletion}>
                        <PasswordField
                            name="deletionPassword"
                            label="Senha atual"
                            value={deletionPassword}
                            onChange={value => {
                                setDeletionPassword(value);
                                setDeletionError("");
                                setDeletionFieldError("");
                                setDeletionSuccess("");
                            }}
                            autoComplete="current-password"
                            visible={deletionPasswordVisible}
                            onToggle={() => setDeletionPasswordVisible(previous => !previous)}
                            disabled={busy}
                            error={deletionFieldError}
                            descriptionId="deletion-description"
                        />

                        <button
                            type="submit"
                            className="settings-submit settings-delete-submit"
                            disabled={busy}
                        >
                            <Trash2 size={18} aria-hidden="true" />
                            {deletionSaving ? "Solicitando..." : "Enviar link de exclusão"}
                        </button>

                        <p className="settings-deletion-hint">
                            Sua conta permanece ativa até que você confirme a exclusão.
                        </p>
                    </form>
                </section>
            </div>
        </main>
    );
}

export default Settings;
