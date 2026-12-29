import { Outlet } from "react-router-dom";
import Sidebar from "./Sidebar";
import { AppDataProvider } from "../../state/AppDataContext";
import { FocusSessionProvider } from "../../state/FocusSessionContext";
import "./AppShell.css";

export default function AppShell() {
  return (
    <AppDataProvider>
      <FocusSessionProvider>
        <div className="app-shell">
          <Sidebar />
          <main className="app-main">
            <Outlet />
          </main>
        </div>
      </FocusSessionProvider>
    </AppDataProvider>
  );
}
