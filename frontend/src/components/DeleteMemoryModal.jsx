import { useState } from "react";
import { Trash2 } from "lucide-react";
import { useAuth } from "../contexts/AuthContext";

import MemoryDialog from "./MemoryDialog";

const API_URL = import.meta.env.VITE_API_URL;

function DeleteMemoryModal({ memory, onDeleted, onClose }) {

    const { token, logout } = useAuth();

    const [deleting, setDeleting] = useState(false);
    const [error, setError] = useState("");

    async function deleteMemory() {

        if (deleting) return;

        setDeleting(true);
        setError("");

        try {
            const response = await fetch(
                `${API_URL}/memories/me/${memory.uuid}`,
                {
                    method: "DELETE",
                    headers: {
                        Authorization: `Bearer ${token}`
                    }
                }
            );

            if (response.status === 401) {
                logout();
                return;
            }

            if (!response.ok) {
                const data = await response.json().catch(() => ({}));

                setError(
                    data.message ||
                    "Não foi possível excluir a memória."
                );

                return;
            }

            onClose();
            onDeleted(memory.uuid);

        } catch {
            setError("Não foi possível conectar ao servidor.");
        } finally {
            setDeleting(false);
        }
    }

    return (
        <MemoryDialog
            title="Excluir memória?"
            onClose={onClose}
            busy={deleting}
        >

            <div className="memory-delete-content">

                <div className="memory-delete-icon">
                    <Trash2 size={32} />
                </div>

                <strong>{memory.title}</strong>

                <p>
                    Esta memória será excluída permanentemente.
                    Essa ação não poderá ser desfeita.
                </p>

            </div>

            {error && (
                <p className="message error" role="alert">
                    {error}
                </p>
            )}

            <div className="memory-dialog-actions">

                <button
                    type="button"
                    onClick={onClose}
                    disabled={deleting}
                >
                    Cancelar
                </button>

                <button
                    type="button"
                    className="memory-dialog-delete"
                    onClick={deleteMemory}
                    disabled={deleting}
                >
                    <Trash2 size={17} />
                    {deleting ? "Excluindo..." : "Excluir memória"}
                </button>

            </div>

        </MemoryDialog>
    );
}

export default DeleteMemoryModal;