import { useEffect, useRef, useId } from "react";
import { X } from "lucide-react";

import "../styles/memoryManagementModal.css";

function MemoryDialog({
    title,
    children,
    onClose,
    busy,
    closeOnBackdrop = true
})  {

    const dialogRef = useRef(null);
    const titleID = useId();

    useEffect(() => {
        const dialog = dialogRef.current;

        dialog.showModal();

        return () => dialog.close();
    }, []);

    return (
        <dialog
            ref={dialogRef}
            className="memory-management-dialog"
            aria-labelledby={titleID}
            onCancel={event => {
                event.preventDefault();
                if (!busy) onClose();
            }}
            onClick={event => {
                if (
                    closeOnBackdrop &&
                    !busy &&
                    event.target === event.currentTarget
                ) {
                    onClose();
                }
            }}
        >
            <section className="memory-dialog-container">

                <header className="memory-dialog-header">
                    <h2 id={titleID}>{title}</h2>

                    <button
                        type="button"
                        aria-label="Fechar"
                        disabled={busy}
                        onClick={onClose}
                    >
                        <X size={24} />
                    </button>
                </header>

                {children}

            </section>
        </dialog>
    );
}

export default MemoryDialog;