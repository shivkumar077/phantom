import { Header } from './components/Header';
import { PlatformStatusCard } from './components/PlatformStatusCard';

export function App() {
  return (
    <div className="app-shell">
      <Header />
      <main className="main-content">
        <section className="hero" aria-labelledby="hero-title">
          <p className="eyebrow">ENTERPRISE RELIABILITY INTELLIGENCE PLATFORM</p>
          <h1 id="hero-title" className="hero-title">
            Break systems before they break you.
          </h1>
          <p className="hero-subtitle">
            Hybrid reliability verification for software changes and infrastructure—keeping
            proprietary source code inside your private execution boundary.
          </p>
        </section>

        <PlatformStatusCard />
      </main>
    </div>
  );
}
