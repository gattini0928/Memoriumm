import { Outlet } from "react-router-dom";
import Navbar from "./Navbar";
import "../styles/layout.css";

function AppLayout() {

    return (
        <div className="app-layout">

            <Navbar />

            <div className="app-content">
                <Outlet />
            </div>

        </div>
    );
}

export default AppLayout;