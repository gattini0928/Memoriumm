import { BrowserRouter, Routes, Route } from "react-router-dom";

import Welcome from "./pages/Welcome";
import Signup from "./pages/Signup";
import Login from "./pages/Login";
import Profile from "./pages/Profile";
import UserProfile from "./pages/UserProfile";
import Gallery from "./pages/Gallery";
import Feed from "./pages/Feed";
import Settings from "./pages/Settings";
import VerifyEmail from "./pages/VerifyEmail";
import ForgotPassword from "./pages/ForgotPassword";
import ResetPassword from "./pages/ResetPassword";
import DeleteAccount from "./pages/DeleteAccount";
import NotFound from "./pages/errors/NotFound";
import Forbidden from "./pages/errors/Forbidden";
import ServerError from "./pages/errors/ServerError";


import { AuthProvider } from "./contexts/AuthProvider";
import ProtectedRoute from "./components/ProtectedRoute";
import AppLayout from "./components/AppLayout";

function App() {
    return (
        <BrowserRouter>
            <AuthProvider>
                <Routes>

                    <Route path="/" element={<Welcome />} />
                    <Route path="/signup" element={<Signup />} />
                    <Route path="/login" element={<Login />} />
                    <Route path="/verify-email" element={<VerifyEmail />} />
                    <Route path="/forgot-password" element={<ForgotPassword />} />
                    <Route path="/reset-password" element={<ResetPassword />} />
                    <Route path="/403" element={<Forbidden />} />
                    <Route path="/500" element={<ServerError />} />
                    <Route path="*" element={<NotFound />} />

                    <Route element={<ProtectedRoute />}>
                        <Route element={<AppLayout />}>

                            <Route path="/profile" element={<Profile />} />
                            <Route path="/profile/:userID" element={<UserProfile />} />
                            <Route path="/feed" element={<Feed />} />
                            <Route path="/gallery" element={<Gallery />} />
                            <Route path="/notifications" element={<h1>Notificações</h1>} />
                            <Route path="/settings" element={<Settings />} />
                            <Route path="/delete-account" element={<DeleteAccount />} />

                        </Route>
                    </Route>

                </Routes>
            </AuthProvider>
        </BrowserRouter>
    );
}

export default App;