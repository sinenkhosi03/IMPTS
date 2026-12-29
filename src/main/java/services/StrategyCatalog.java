package services;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

import strategies.CategoryBalanceStrategy;
import strategies.EarliestDeadlineFirstStrategy;
import strategies.SchedulingStrategy;
import strategies.SlackFocusStrategy;
import strategies.WeightedFocusStrategy;
import utils.Category;

/**
 * The single place that knows which scheduling strategies exist and how to build one.
 *
 * <p>Before this class, {@code api.ApiHandler} carried the same {@code switch} over strategy names twice — once inline in
 * {@code handleSchedule} and again in its private {@code createStrategy} — so adding a strategy meant editing two blocks that could
 * silently drift apart. Now both go through {@link #create(String, Category)}, and the catalogue served to the frontend over
 * {@code GET /api/strategies} is built by asking each strategy to describe itself, so the names, descriptions and weightings the UI
 * renders come from the strategy classes themselves rather than a second hand-written list.</p>
 *
 * <p><b>Collaborators:</b> used by {@code api.ApiHandler}; builds the implementations in {@code strategies}.</p>
 */
public class StrategyCatalog {

    /**
     * Every strategy the app offers, keyed by the id clients send. Insertion order is the order the UI lists them in.
     * Adding a strategy means adding one line here and nothing else.
     */
    private static final Map<String, Function<Category, SchedulingStrategy>> BUILDERS = new LinkedHashMap<>();

    static {
        BUILDERS.put("deadline", focus -> new EarliestDeadlineFirstStrategy());
        BUILDERS.put("focus", WeightedFocusStrategy::new);
        BUILDERS.put("slack", SlackFocusStrategy::new);
        BUILDERS.put("balance", CategoryBalanceStrategy::new);
    }

    /**
     * Builds the strategy registered under {@code strategyId}.
     *
     * @param strategyId the catalogue key, case-insensitive (for example {@code "deadline"})
     * @param focusCategory the focus category to construct focus-aware strategies with;
     *                      ignored by strategies whose {@code usesFocusCategory()} is false
     * @throws IllegalArgumentException if no strategy is registered under that id
     */
    public SchedulingStrategy create(String strategyId, Category focusCategory) {
        if (strategyId == null) {
            throw new IllegalArgumentException("Please choose a scheduling strategy.");
        }

        Function<Category, SchedulingStrategy> builder = BUILDERS.get(strategyId.toLowerCase());

        if (builder == null) {
            throw new IllegalArgumentException("\"" + strategyId + "\" isn't a scheduling strategy IMTPS offers. Please pick another one.");
        }

        return builder.apply(focusCategory);
    }

    /**
     * Builds one instance of every registered strategy so each can describe itself.
     *
     * <p>Instances are constructed with a neutral focus category because only the descriptive methods are read here — the catalogue
     * describes what a strategy <em>does</em>, not what it would produce for a particular focus.</p>
     *
     * @return every available strategy, in catalogue order
     */
    public List<SchedulingStrategy> listAll() {
        return BUILDERS.values()
                .stream()
                .map(builder -> builder.apply(Category.ACADEMIC))
                .collect(Collectors.toList());
    }
}
