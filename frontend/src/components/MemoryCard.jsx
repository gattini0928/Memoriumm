import {
    UserRound,
    Pin,
    Heart,
    Leaf,
    MessageCircle,
    Bookmark
} from "lucide-react";
import "../styles/memoryCard.css";

function MemoryCard({ memory, author }) {

    return (
        <article className="memory-card">

            {memory.pinned && (
                <div className="memory-pinned">
                    <Pin size={14} />
                    Memória fixada
                </div>
            )}

            <header className="memory-header">

                <div className="memory-avatar">
                    {author.profilePicture ? (
                        <img
                            src={author.profilePicture}
                            alt="Foto de perfil"
                        />
                    ) : (
                        <UserRound size={24} />
                    )}
                </div>

                <div className="memory-author">
                    <strong>{author.name}</strong>
                    <span>@{author.username}</span>
                </div>

                <time className="memory-date">
                    {new Date(memory.createdAt)
                        .toLocaleDateString("pt-BR")}
                </time>

            </header>

            <div className="memory-content">

                <h3>{memory.title}</h3>

                <p>{memory.description}</p>

                {memory.photo && (
                    <img
                        className="memory-photo"
                        src={memory.photo}
                        alt={memory.title}
                        loading="lazy"
                    />
                )}

                <div className="memory-tags">
                    {memory.tags?.map(tag => (
                        <span key={tag.id}>
                            {tag.icon} {tag.name}
                        </span>
                    ))}
                </div>

            </div>

            <footer className="memory-actions">

                <span className={memory.liked ? "active" : ""}>
                    <Heart size={19} />
                    {memory.likesCount}
                </span>

                <span className={memory.autumnHyped ? "active" : ""}>
                    <Leaf size={19} />
                    {memory.autumnHypesCount}
                </span>

                <span>
                    <MessageCircle size={19} />
                    {memory.commentsCount}
                </span>

                <span className={memory.favorited ? "active" : ""}>
                    <Bookmark size={19} />
                </span>

            </footer>

        </article>
    );
}

export default MemoryCard;