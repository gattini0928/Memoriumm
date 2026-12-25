import { useEffect, useRef } from "react";
import { Link } from "react-router-dom";

import {
    Bell,
    BellOff,
    UserRound,
    Check,
    X,
    LoaderCircle
} from "lucide-react";

import "../styles/notificationsModal.css";

function NotificationsModal({
    requests,
    loading,
    error,
    processingID,
    onRespond,
    onClose
}) {

    const dialogRef = useRef(null);

    useEffect(() => {

        const dialog = dialogRef.current;

        dialog.showModal();

        return () => dialog.close();

    }, []);

    return (
        <dialog
            ref={dialogRef}
            className="notifications-modal"
            aria-labelledby="notifications-title"
            onCancel={event => {
                event.preventDefault();
                onClose();
            }}
            onClick={event => {
                if (event.target === event.currentTarget) {
                    onClose();
                }
            }}
        >

            <section className="notifications-container">

                <header className="notifications-header">

                    <Bell size={24} />

                    <h2 id="notifications-title">
                        Notificações
                    </h2>

                    <button
                        type="button"
                        onClick={onClose}
                        aria-label="Fechar notificações"
                    >
                        <X size={24} />
                    </button>

                </header>

                <div className="notifications-heading">
                    <h3>Solicitações para seguir você</h3>
                    <span>{requests.length}</span>
                </div>

                {error && (
                    <p className="message error" role="alert">
                        {error}
                    </p>
                )}

                <div className="notifications-list">

                    {loading ? (

                        <div className="notifications-empty">
                            <LoaderCircle size={26} />
                            <p>Carregando...</p>
                        </div>

                    ) : requests.length === 0 ? (

                        <div className="notifications-empty">
                            <BellOff size={40} />
                            <h3>Nenhuma solicitação</h3>
                            <p>Não há solicitações pendentes.</p>
                        </div>

                    ) : (

                        requests.map(request => (

                            <article
                                className="notification-request"
                                key={request.uuid}
                            >

                                <Link
                                    className="notification-user"
                                    to={`/profile/${request.requester.uuid}`}
                                    onClick={onClose}
                                >

                                    <div className="notification-avatar">

                                        {request.requester.profilePicture ? (
                                            <img
                                                src={request.requester.profilePicture}
                                                alt={`Foto de ${request.requester.username}`}
                                            />
                                        ) : (
                                            <UserRound size={26} />
                                        )}

                                    </div>

                                    <div className="notification-info">

                                        <strong>
                                            {request.requester.name}
                                        </strong>

                                        <span>
                                            @{request.requester.username}
                                        </span>

                                        <p>Solicitou seguir você.</p>

                                        <time>
                                            {new Date(request.createdAt)
                                                .toLocaleDateString("pt-BR")}
                                        </time>

                                    </div>

                                </Link>

                                <div className="notification-actions">

                                    <button
                                        type="button"
                                        className="notification-reject"
                                        disabled={processingID !== null}
                                        onClick={() =>
                                            onRespond(request.uuid, "reject")
                                        }
                                    >
                                        <X size={17} />
                                        Recusar
                                    </button>

                                    <button
                                        type="button"
                                        className="notification-accept"
                                        disabled={processingID !== null}
                                        onClick={() =>
                                            onRespond(request.uuid, "accept")
                                        }
                                    >
                                        {processingID === request.uuid ? (
                                            <LoaderCircle size={17} />
                                        ) : (
                                            <Check size={17} />
                                        )}

                                        Aceitar
                                    </button>

                                </div>

                            </article>

                        ))

                    )}

                </div>

            </section>

        </dialog>
    );
}

export default NotificationsModal;