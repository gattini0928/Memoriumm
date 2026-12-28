import { ShieldAlert, ArrowLeft } from "lucide-react";
import { Link } from "react-router-dom";
import "../../styles/errorPages.css";

export default function Forbidden() {
    return (
        <main className="error-page">
            <section className="error-page-card" aria-labelledby="error-page-title">
                <ShieldAlert className="error-page-icon" size={48} aria-hidden="true" />
                <span className="error-page-code">403</span>
                <h1 id="error-page-title">Acesso proibido</h1>
                <p>Você não tem permissão para acessar esta página.</p>
                <Link className="error-page-link" to="/feed">
                    <ArrowLeft size={18} />
                    Voltar ao Feed
                </Link>
            </section>
        </main>
    );
}
