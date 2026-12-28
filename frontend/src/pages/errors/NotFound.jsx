import { MapPinOff, ArrowLeft } from "lucide-react";
import { Link } from "react-router-dom";
import "../../styles/errorPages.css";

export default function NotFound() {
    return (
        <main className="error-page">
            <section className="error-page-card" aria-labelledby="error-page-title">
                <MapPinOff className="error-page-icon" size={48} aria-hidden="true" />
                <span className="error-page-code">404</span>
                <h1 id="error-page-title">Página não encontrada</h1>
                <p>A página que você procura não existe ou foi movida.</p>
                <Link className="error-page-link" to="/feed">
                    <ArrowLeft size={18} />
                    Voltar ao Feed
                </Link>
            </section>
        </main>
    );
}
