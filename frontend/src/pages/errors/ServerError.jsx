import { ServerCrash, ArrowLeft } from "lucide-react";
import { Link } from "react-router-dom";
import "../../styles/errorPages.css";

export default function ServerError() {
    return (
        <main className="error-page">
            <section className="error-page-card" aria-labelledby="error-page-title">
                <ServerCrash className="error-page-icon" size={48} aria-hidden="true" />
                <span className="error-page-code">500</span>
                <h1 id="error-page-title">Algo deu errado</h1>
                <p>Não foi possível concluir sua solicitação. Tente novamente mais tarde.</p>
                <Link className="error-page-link" to="/feed">
                    <ArrowLeft size={18} />
                    Voltar ao Feed
                </Link>
            </section>
        </main>
    );
}
