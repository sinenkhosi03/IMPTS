package strategies;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

import models.Task;
import utils.Category;


/**
 * Orders tasks by a weighted score combining four factors — focus-category match, importance, urgency, and effort, so that tasks relevant to the
 * user's chosen {@link #focusMode} tend to rise to the top.
 *
 * <p>Unlike {@link EarliestDeadlineFirstStrategy}, this strategy holds mutable state ({@link #focusMode}) rather than being purely stateless,
 * see {@link #setFocusMode(Category)}.</p>
 *
 * <p><b>Collaborators:</b> listed and constructed by {@code services.StrategyCatalog}; used by {@code services.Scheduler}.</p>
 */
public class WeightedFocusStrategy implements SchedulingStrategy {

    // Weight given to each factor in the final score.
    private static final double FOCUS_WEIGHT = 0.40;
    private static final double IMPORTANCE_WEIGHT = 0.30;
    private static final double URGENCY_WEIGHT = 0.20;
    private static final double EFFORT_WEIGHT = 0.10;

    /** Which category to weight toward; not final because {@link #setFocusMode} lets the user change focus without rebuilding the strategy. */
    private Category focusMode;

    /** @param focusMode the category to weight tasks toward */
    public WeightedFocusStrategy(Category focusMode) {
        this.focusMode = focusMode;
    }


    /**
     * Creates the strategy with a default focus mode of {@link Category#ACADEMIC}, to be changed later via {@link #setFocusMode(Category)}.
     */
    public WeightedFocusStrategy(){
        this.focusMode = Category.ACADEMIC;
    }


    /** Sorts tasks by {@link #calculateScore(Task, LocalDateTime)}, highest score first. */
    @Override
    public List<Task> generateSchedule(List<Task> tasks, LocalDateTime referenceTime) {

        // Create a copy so the original task list is not changed.
        List<Task> schedule = new ArrayList<>(tasks);

        // Higher weighted scores are scheduled first; ties (which the score alone
        // leaves to arbitrary insertion order) fall back to the earlier deadline.
        schedule.sort(
            Comparator
                .<Task>comparingDouble(task -> calculateScore(task, referenceTime))
                .reversed()
                .thenComparing(Task::getDeadline)
        );

        return schedule;
    }

    /**
      * Calculate the final weighted score for a task.
      *
      * The score considers:
      * 1. Focus match
      * 2. Importance
      * 3. Urgency
      * 4. Effort
      */
    private double calculateScore(Task task, LocalDateTime referenceTime) {

        double focusScore = calculateFocusScore(task);
        double importanceScore = task.getImportance().getWeight();
        double urgencyScore = calculateUrgencyScore(task, referenceTime);
        double effortScore = task.getEffort().getWeight();

        return (focusScore * FOCUS_WEIGHT)
             + (importanceScore * IMPORTANCE_WEIGHT)
             + (urgencyScore * URGENCY_WEIGHT)
             + (effortScore * EFFORT_WEIGHT);
    }

    /** A task receives a higher focus score when its category matches the user's selected focus mode. */
    private double calculateFocusScore(Task task) {

        if (task.getCategory() == focusMode) {
            return 3;
        }

        return 1;
    }

    /**
      * Calculate urgency using the amount of time remaining
      * before the deadline.
      *
      * 3 = very urgent
      * 2 = moderately urgent
      * 1 = less urgent
      */
    private double calculateUrgencyScore(Task task, LocalDateTime referenceTime) {

        // referenceTime (not LocalDateTime.now()) is used so every task in one scheduling run is judged
        // against the same instant, and so tests can pass a fixed time instead of a moving one.

        // Overdue tasks receive the highest urgency.
        if (task.getDeadline().isBefore(referenceTime)) {
            return 3;
        }

        Duration remaining = Duration.between(referenceTime, task.getDeadline());

        long hoursRemaining = remaining.toHours();

        if (hoursRemaining <= 24) {
            return 3;
        } else if (hoursRemaining <= 72) {
            return 2;
        } else {
            return 1;
        }
    }

    /** @return the category tasks are currently being weighted toward. */
    public Category getFocusMode(){
        return this.focusMode;
    }


    /**
     * Changes the focus category.
     *
     * @param mode the new focus category
     */
    public void setFocusMode(Category mode){
        this.focusMode = mode;
    }

    @Override
    public String getStrategyName(){
        return "Weighted Focus Mode";
    }

    @Override
    public String getStrategyId() {
        return "focus";
    }

    @Override
    public String getDescription() {
        return "Prioritises tasks using a score that considers your selected focus category together with "
             + "importance, urgency and effort.";
    }

    /** Percentages are derived from this class's own weight constants, so the text can't drift from the scoring maths. */
    @Override
    public List<String> getHowItWorks() {
        return List.of(
            "Focus category contributes " + asPercentage(FOCUS_WEIGHT) + " of the score.",
            "Importance contributes " + asPercentage(IMPORTANCE_WEIGHT) + ".",
            "Urgency contributes " + asPercentage(URGENCY_WEIGHT) + ".",
            "Effort contributes " + asPercentage(EFFORT_WEIGHT) + "."
        );
    }

    private String asPercentage(double weight) {
        return Math.round(weight * 100) + "%";
    }

    @Override
    public String getBestFor() {
        return "Useful when you want to give more attention to a particular area such as Academic, Family, Health or Leisure.";
    }

    @Override
    public boolean usesFocusCategory() {
        return true;
    }

    @Override
    public List<String> getStrengths() {
        return List.of(
            "The only strategy where your chosen focus category genuinely drives the order — a focus match ("
                + asPercentage(FOCUS_WEIGHT) + ") can outweigh a full importance swing ("
                + asPercentage(IMPORTANCE_WEIGHT) + "), which is a deliberate design choice, not an oversight.",
            "Reads every task attribute — focus, importance, urgency and effort all contribute to the score.",
            "The weighting order (focus, then importance, then urgency, then effort) matches the coefficients, so the ranking is easy to justify.",
            "Fully tunable — the four weight constants are the entire policy."
        );
    }

    @Override
    public List<String> getLimitations() {
        return List.of(
            "Urgency is only 3 coarse buckets (due within a day, within three days, or later), so a task due in 4 days and one due in 40 days score identically, and 24 versus 25 hours remaining flips the whole bucket.",
            "Blind to duration versus deadline, the same gap as Earliest Deadline First — the score doesn't know whether a task can actually fit before its deadline.",
            "Rewards high effort — front-loads demanding work, a legitimate stance, but the opposite (\"quick wins first\") is equally defensible and worth stating explicitly rather than leaving implicit.",
            "Focus match is binary — a category either matches (score 3) or doesn't (score 1); there's no partial credit for a related category."
        );
    }

    @Override
    public String getTradeOff() {
        return "Prioritises whatever you say you care about, even at deadline cost — at the cost of the deadline-safety guarantee Earliest Deadline First gives you.";
    }
}
