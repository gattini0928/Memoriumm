import MemoryDialog from "./MemoryDialog";
import MemoryCard from "./MemoryCard";

function MemoryDetailsModal({
    memory,
    onUpdated,
    onDeleted,
    onClose
}) {

    return (
        <MemoryDialog
            title="Memória"
            onClose={onClose}
        >

            <div className="gallery-memory-detail">

                <MemoryCard
                    memory={memory}
                    author={memory.author}
                    onUpdated={onUpdated}
                    onDeleted={onDeleted}
                />

            </div>

        </MemoryDialog>
    );
}

export default MemoryDetailsModal;