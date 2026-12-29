import {
  ArrowRightLeft,
  CircleMinus,
  CirclePlus,
  Clock3,
  Scale,
  Target,
  TimerReset,
  type LucideIcon,
} from "lucide-react";
import { useAppData } from "../state/AppDataContext";
import "./StrategiesPage.css";

/**
 * Icons are the only strategy detail defined here — they're a presentation
 * choice with no backend meaning. Every other piece of strategy content (name,
 * description, rules, weightings, strengths, trade-offs, when to use it) comes
 * from the backend, which builds it from the strategy classes themselves. That
 * way this page can never drift out of step with how a strategy actually works.
 */
const strategyIcons: Record<string, LucideIcon> = {
  deadline: Clock3,
  focus: Target,
  slack: TimerReset,
  balance: Scale,
};

export default function StrategiesPage() {
  const { strategies, loading, error } = useAppData();

  return (
    <div className="strategies-page">
      <header className="strategies-header">
        <span>Scheduling guide</span>
        <h1>About Strategies</h1>
        <p>
          Each strategy prioritises your tasks differently depending on what you
          want your schedule to focus on. None of them is simply "better" —
          each one trades something away to get what it's good at, and that
          trade-off is worth knowing before you pick one.
        </p>
      </header>

      {loading && (
        <section className="strategies-list">
          <p>Loading strategies...</p>
        </section>
      )}

      {!loading && error && (
        <section className="strategies-list">
          <p>{error}</p>
        </section>
      )}

      {!loading && !error && strategies.length === 0 && (
        <section className="strategies-list">
          <p>No scheduling strategies are available.</p>
        </section>
      )}

      {!loading && !error && strategies.length > 0 && (
        <section className="strategies-list">
          {strategies.map(
            ({ id, name, description, howItWorks, bestFor, strengths, limitations, tradeOff }) => {
              const Icon = strategyIcons[id] ?? Target;

              return (
                <article className="strategy-section" key={id}>
                  <div className="strategy-title">
                    <div className="strategy-icon">
                      <Icon size={22} />
                    </div>
                    <div>
                      <h2>{name}</h2>
                      <p>{description}</p>
                    </div>
                  </div>

                  <div className="strategy-information">
                    <div>
                      <h3>How it works</h3>
                      <ul>
                        {howItWorks.map((step) => (
                          <li key={step}>{step}</li>
                        ))}
                      </ul>
                    </div>

                    <div className="strategy-best-for">
                      <h3>When to use it</h3>
                      <p>{bestFor}</p>
                    </div>
                  </div>

                  <div className="strategy-analysis">
                    <div className="strategy-good-at">
                      <h3><CirclePlus size={16} />Good at</h3>
                      <ul>
                        {strengths.map((point) => (
                          <li key={point}>{point}</li>
                        ))}
                      </ul>
                    </div>

                    <div className="strategy-gives-up">
                      <h3><CircleMinus size={16} />What it gives up</h3>
                      <ul>
                        {limitations.map((point) => (
                          <li key={point}>{point}</li>
                        ))}
                      </ul>
                    </div>
                  </div>

                  <div className="strategy-tradeoff">
                    <ArrowRightLeft size={17} />
                    <p>{tradeOff}</p>
                  </div>
                </article>
              );
            },
          )}
        </section>
      )}
    </div>
  );
}
