package strategies;

import java.time.LocalDateTime;
import java.util.List;

import models.Task;


/**
 * Strategy interface for deciding the priority order tasks should be scheduled in.
 *
 * <p>Implementations only decide <em>order</em>, turning that order into actual start/end timestamps is {@code services.Scheduler}'s job, not
 * this interface's. Current implementations: {@link EarliestDeadlineFirstStrategy}, {@link WeightedFocusStrategy},
 * {@link SlackFocusStrategy} and {@link CategoryBalanceStrategy}.</p>
 *
 * <p>Each implementation also describes <em>itself</em> — id, name, description, how it works, when to use it, whether it reads the
 * focus category, and (for the "About Strategies" page) what it's good at, what it gives up, and its central trade-off. That
 * description is the single source of truth for the strategy catalogue: {@code services.StrategyCatalog} collects it
 * and {@code api.ApiHandler} serves it over {@code GET /api/strategies}, so no other layer (and no frontend page) needs its own copy.
 * Descriptions that mention weightings must derive them from the implementation's own weight constants, never restate them as literals.</p>
 *
 * <p><b>Collaborators:</b> held and invoked by {@code services.Scheduler}; listed and constructed by {@code services.StrategyCatalog}.</p>
 */
public interface SchedulingStrategy {

    /**
     * sinenkhosi modified the method adding the referenceTime parameter
     * 
     * @param tasks         the tasks to order; implementations should not
     *                      mutate this list, returning a new ordered list instead
     * @param referenceTime the "now" to measure urgency/overdue-ness against
     * @return {@code tasks} reordered by this strategy's priority rules
     */
    List<Task> generateSchedule(List<Task> tasks, LocalDateTime referenceTime);


    /**
     *  sinenkhosi added this method to get the name of the implemented strategy
     * 
     *  @return a human-readable name for this strategy, shown in the UI. 
    */
    String getStrategyName();


    /**
     * @return the stable lookup key used by the API and the frontend
     *         (for example {@code "deadline"}), matching the value clients
     *         send as {@code strategy} on {@code POST /api/schedules/generate}
     */
    String getStrategyId();


    /** @return one or two sentences explaining what this strategy prioritises. */
    String getDescription();


    /**
     * @return the ordered rules this strategy applies, one per line, phrased
     *         for an end user. Any percentage or weighting mentioned here must
     *         be computed from this class's own weight constants so the text
     *         can never drift out of step with the scoring maths.
     */
    List<String> getHowItWorks();


    /** @return a short note on the situation this strategy suits. */
    String getBestFor();


    /**
     * @return {@code true} when this strategy reads the user's selected focus
     *         category, so the UI knows whether to offer a focus picker for it
     */
    boolean usesFocusCategory();


    /**
     * @return 3-5 things this strategy does well, one per line, phrased for an
     *         end user (e.g. "Minimises worst-case lateness"). Each point should
     *         follow from how this class actually orders tasks, not be a generic
     *         claim any strategy could make.
     */
    List<String> getStrengths();


    /**
     * @return 3-5 things this strategy sacrifices to get those strengths, one
     *         per line (e.g. "Importance is nearly dead as a factor"). Naming the
     *         real cost of a strategy is what lets someone choose between them
     *         instead of assuming one is simply "better".
     */
    List<String> getLimitations();


    /**
     * @return a single sentence of the form "Prioritises X — at the cost of Y.",
     *         summarising this strategy's central trade-off so it can be read
     *         without working through {@link #getStrengths()} and
     *         {@link #getLimitations()} in full.
     */
    String getTradeOff();
}
