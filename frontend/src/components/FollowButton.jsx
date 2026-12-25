import {
    UserRoundPlus,
    UserRoundCheck,
    Clock,
    LoaderCircle
} from "lucide-react";

import "../styles/followButton.css";

function FollowButton({
    status,
    followBack = false,
    loading = false,
    disabled = false,
    onClick
}) {

    if (status === null) return null;

    const states = {
        none: {
            icon: UserRoundPlus,
            label: followBack ? "Seguir de volta" : "Seguir",
            tooltip: "Seguir usuário"
        },
        following: {
            icon: UserRoundCheck,
            label: "Seguindo",
            tooltip: "Deixar de seguir"
        },
        requested: {
            icon: Clock,
            label: "Solicitado",
            tooltip: "Cancelar solicitação"
        }
    };

    const { icon: Icon, label, tooltip } = states[status];

    return (
        <button
            type="button"
            className={`follow-btn ${status}`}
            onClick={onClick}
            disabled={disabled || loading}
            title={tooltip}
            aria-label={tooltip}
        >
            {loading ? (
                <LoaderCircle
                    size={16}
                    className="follow-spinner"
                />
            ) : (
                <Icon size={16} />
            )}

            {loading ? "Aguarde..." : label}
        </button>
    );
}

export default FollowButton;