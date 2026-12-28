import { useRef, useState } from "react";
import { useLocation, useNavigate, useSearchParams } from "react-router-dom";
import {
    Trash2,
    AlertTriangle,
    AlertCircle,
    ArrowLeft,
    LoaderCircle
} from "lucide-react";

import { useAuth } from "../contexts/AuthContext";
import logo from "../assets/memoriumm-desktop.svg";
import "../styles/deleteAccount.css";

const API_URL = import.meta.env.VITE_API_URL;

function DeleteAccount() {

    const { user, token, logout } = useAuth();

    const [searchParams] = useSearchParams();
    const navigate = useNavigate();
    const location = useLocation();

    const [confirmed, setConfirmed] = useState(false);
    const [deleting, setDeleting] = useState(false);
    const [error, setError] = useState("");

    const requestInProgress = useRef(false);

    const deletionToken = searchParams.get("token") || "";
    const validLink = /^[A-Za-z0-9_-]{43}$/.test(deletionToken);

    function redirectToLogin() {
        logout();

        navigate("/login", {
            replace: true,
            state: {
                from: {
                    pathname: location.pathname,
                    search: location.search
                }
            }
        });
    }

    async function confirmAccountDeletion(event) {

        event.preventDefault();

        if (requestInProgress.current || !confirmed || !validLink) return;

        if (!token) {
            redirectToLogin();
            return;
        }

        requestInProgress.current = true;
        setDeleting(true);
        setError("");

        try {

            const response = await fetch(
                `${API_URL}/users/me/deletion/confirm`,
                {
                    method: "POST",
                    headers: {
                        Authorization: `Bearer ${token}`,
                        "Content-Type": "application/json"
                    },
                    referrerPolicy: "no-referrer",
                    body: JSON.stringify({
                        token: deletionToken
                    })
                }
            );

            if (response.status === 401) {
                redirectToLogin();
                return;
            }

            if (response.status === 204) {

                try {
                    await logout();
                } finally {
                    window.location.replace("/login?accountDeleted=1");
                }

                return;
            }

            const data = await response.json().catch(() => ({}));

            if (response.status === 400) {
                setError(
                    "Este link pode estar inválido, expirado, já utilizado ou não pertencer à conta conectada. Confira a conta ou solicite um novo link em Configurações."
                );
                return;
            }

            setError(
                data?.message ||
                (response.status === 403
                    ? "Você não tem permissão para realizar esta operação."
                    : "Não foi possível confirmar a exclusão da conta.")
            );

        } catch {

            setError(
                "Não foi possível confirmar o resultado da solicitação. Confira sua conta antes de tentar novamente."
            );

        } finally {

            requestInProgress.current = false;
            setDeleting(false);
        }
    }

    return (
        <main className="delete-account-page">

            <img
                src={logo}
                className="delete-account-logo"
                alt="Memoriumm"
            />

            <section
                className="delete-account-card"
                aria-labelledby="delete-account-title"
            >

                <div className="delete-account-icon">
                    <Trash2 size={30} aria-hidden="true" />
                </div>

                <h1 id="delete-account-title">
                    {validLink ? "Excluir sua conta" : "Link inválido"}
                </h1>

                {validLink ? (
                    <>
                        <p className="delete-account-description">
                            Você está prestes a excluir definitivamente sua conta.
                        </p>

                        {user && (
                            <div className="delete-account-user">
                                <span>Conta conectada</span>
                                <strong>{user.name}</strong>
                                <span className="delete-account-username">
                                    @{user.username}
                                </span>
                            </div>
                        )}

                        <div className="delete-account-warning">
                            <AlertTriangle size={21} aria-hidden="true" />
                            <p>
                                Suas memórias e os demais dados vinculados à conta
                                serão excluídos. Essa ação não poderá ser desfeita.
                            </p>
                        </div>

                        {error && (
                            <div className="delete-account-error" role="alert">
                                <AlertCircle size={20} aria-hidden="true" />
                                <span>{error}</span>
                            </div>
                        )}

                        <form
                            className="delete-account-form"
                            onSubmit={confirmAccountDeletion}
                            aria-busy={deleting}
                        >
                            <label className="delete-account-confirmation">
                                <input
                                    type="checkbox"
                                    checked={confirmed}
                                    onChange={event => {
                                        setConfirmed(event.target.checked);
                                        setError("");
                                    }}
                                    disabled={deleting}
                                    required
                                />
                                <span>
                                    Entendo que a exclusão é definitiva.
                                </span>
                            </label>

                            <div className="delete-account-actions">
                                <button
                                    type="submit"
                                    className="delete-account-submit"
                                    disabled={!confirmed || deleting}
                                >
                                    {deleting ? (
                                        <LoaderCircle
                                            className="delete-account-spinner"
                                            size={19}
                                            aria-hidden="true"
                                        />
                                    ) : (
                                        <Trash2 size={19} aria-hidden="true" />
                                    )}

                                    {deleting
                                        ? "Excluindo conta..."
                                        : "Excluir minha conta"}
                                </button>

                                <button
                                    type="button"
                                    className="delete-account-cancel"
                                    disabled={deleting}
                                    onClick={() => navigate("/settings", { replace: true })}
                                >
                                    <ArrowLeft size={18} aria-hidden="true" />
                                    Cancelar
                                </button>
                            </div>
                        </form>
                    </>
                ) : (
                    <>
                        <p className="delete-account-description" role="alert">
                            O link de exclusão está ausente ou incorreto.
                            Solicite um novo link em Configurações.
                        </p>

                        <button
                            type="button"
                            className="delete-account-cancel"
                            onClick={() => navigate("/settings", { replace: true })}
                        >
                            <ArrowLeft size={18} aria-hidden="true" />
                            Voltar às configurações
                        </button>
                    </>
                )}

            </section>

        </main>
    );
}

export default DeleteAccount;
