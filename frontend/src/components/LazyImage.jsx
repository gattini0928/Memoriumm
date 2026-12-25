import { useState } from "react";
import { ImageOff } from "lucide-react";

import "../styles/lazyImage.css";

function LazyImage({ src, alt, className = "" }) {

    return (
        <ImageContent
            key={src}
            src={src}
            alt={alt}
            className={className}
        />
    );
}

function ImageContent({ src, alt, className }) {

    const [status, setStatus] = useState("loading");

    return (
        <div className={`lazy-image-wrapper ${status}`}>

            {status === "loading" && (
                <div
                    className="image-skeleton"
                    aria-hidden="true"
                />
            )}

            {status === "error" ? (
                <div className="image-load-error">
                    <ImageOff size={32} />
                    <span>Imagem indisponível</span>
                </div>
            ) : (
                <img
                    className={`lazy-image ${className}`}
                    src={src}
                    alt={alt}
                    loading="lazy"
                    decoding="async"
                    onLoad={() => setStatus("loaded")}
                    onError={() => setStatus("error")}
                />
            )}

        </div>
    );
}

export default LazyImage;