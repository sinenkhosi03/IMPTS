package strategies;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

import models.Task;
import utils.Category;


/**
 * Orders tasks using Least Slack Time (LST) — slack = time remaining until deadline minus task duration — weighted against the user's
 * selected focus category, so that focus-matched tasks can rise ahead of less urgent, less relevant ones without ever burying a
 * genuinely critical task behind a merely well-matched one.
 *
 * <p><b>Collaborators:</b> listed and constructed by {@code services.StrategyCatalog}; used by {@code services.Scheduler}.</p>
 */
public class SlackFocusStrategy implements SchedulingStrategy 
{

    // Weight given to each factor when combining scores within a tier.
    private static final double URGENCY_WEIGHT = 0.60;
    private static final double FOCUS_WEIGHT = 0.40;

    // A slack ratio => this magnitude is treated as "as urgent as it gets" for normalization purposes, so a single very-overdue outlier doesn't compress every other task's urgency score toward zero.
    private static final double MAX_REASONABLE_SLACK_RATIO = 3.0;

    private Category focusMode;

    /** @param focusMode the category to weight tasks toward */
    public SlackFocusStrategy(Category focusMode) 
    {
        this.focusMode = focusMode;
    }

    //Creates the strategy with a default focus mode, to be changed later via setFocusMode
    public SlackFocusStrategy() 
    {
        this.focusMode = Category.ACADEMIC;
    }

    /**
     * Sorts tasks by tier first (critical slack always before non-critical), then by {@link #calculateScore(Task, LocalDateTime)} within
     * each tier, with a deterministic tie-breaker chain: lowest slack ratio, then earliest deadline, then higher importance, then original
     * list order (preserved automatically, since {@link List#sort} is a stable sort).
     */
    @Override
    public List<Task> generateSchedule(List<Task> tasks, LocalDateTime referenceTime) 
    {

        // Create a copy so the original task list is not changed.
        List<Task> schedule = new ArrayList<>(tasks);

        schedule.sort
        (
            Comparator
                // Critical tasks (slack <= 0) always sort before non-critical ones.
                .comparing((Task task) -> isCritical(task, referenceTime) ? 0 : 1)
                // Within a tier, higher combined score first.
                .thenComparing(Comparator.<Task>comparingDouble(task -> calculateScore(task, referenceTime)).reversed())
                // Tie-breaker 1: lower slack ratio first (more urgent).
                .thenComparingDouble(task -> calculateSlackRatio(task, referenceTime))
                // Tie-breaker 2: earlier deadline first.
                .thenComparing(Task::getDeadline)
                // Tie-breaker 3: higher importance first.
                .thenComparing(Comparator.<Task, Integer>comparing(task -> task.getImportance().getWeight()).reversed())
        );

        return schedule;
    }

    // A task is critical when it has zero or negative slack no room left, or already overdue.
    private boolean isCritical(Task task, LocalDateTime referenceTime) 
    {
        return calculateSlackMinutes(task, referenceTime) <= 0;
    }

    /**
     * Raw slack in minutes: time remaining until the deadline, minus how long the task takes.
     * Negative means the task is already behind; zero means exactly no room to spare.
     */
    private long calculateSlackMinutes(Task task, LocalDateTime referenceTime) 
    {
        Duration remaining = Duration.between(referenceTime, task.getDeadline());
        return remaining.toMinutes() - task.getDurationMinutes();
    }

    /**
     * Slack normalized against the task's own duration, so tasks with the same raw slack in minutes are not
     * treated as equally urgent the ratio scales urgency relative to how much work the task actually represents.
     */
    private double calculateSlackRatio(Task task, LocalDateTime referenceTime) 
    {

        int duration = task.getDurationMinutes();

        if (duration <= 0) 
        {
            return calculateSlackMinutes(task, referenceTime) <= 0 ? -MAX_REASONABLE_SLACK_RATIO : MAX_REASONABLE_SLACK_RATIO;
        }

        return (double) calculateSlackMinutes(task, referenceTime) / duration;
    }

    //Combines normalized urgency and focus match into a single score, highest first.
     
    private double calculateScore(Task task, LocalDateTime referenceTime) 
    {

        double urgencyScore = calculateUrgencyScore(task, referenceTime);
        double focusScore = calculateFocusScore(task);

        return (urgencyScore * URGENCY_WEIGHT) + (focusScore * FOCUS_WEIGHT);
    }

    // Normalizes slack ratio into a 0-1 urgency score: 1.0 for maximally urgent (very negative slack), 0.0 for maximally comfortable(slack ratio at or beyond.
     
    private double calculateUrgencyScore(Task task, LocalDateTime referenceTime) 
    {

        double ratio = calculateSlackRatio(task, referenceTime);

        // Clamp ratio before normalizing.
        double clamped = Math.max(-MAX_REASONABLE_SLACK_RATIO, Math.min(MAX_REASONABLE_SLACK_RATIO, ratio));

        // Map clamped ratio  onto urgency; more negative ratio means higher urgency.
        return 1.0 - ((clamped + MAX_REASONABLE_SLACK_RATIO) / (2 * MAX_REASONABLE_SLACK_RATIO));
    }

    /**
     * A task receives a higher focus score (1.0) when its category matches the user's selected focus mode, and a lower score (0.0)
     * otherwise. Kept binary and normalized to 0-1
     */
    private double calculateFocusScore(Task task) 
    {
        return task.getCategory() == focusMode ? 1.0 : 0.0;
    }

    /** @return the category tasks are currently being weighted toward. */
    public Category getFocusMode() 
    {
        return this.focusMode;
    }

    /**
     * Changes the focus category.
     *
     * @param mode the new focus category
     */
    public void setFocusMode(Category mode) 
    {
        this.focusMode = mode;
    }

    @Override
    public String getStrategyName() 
    {
        return "Slack Focus";
    }

    @Override
    public String getStrategyId() 
    {
        return "slack";
    }

    @Override
    public String getDescription() 
    {
        return "Looks at how much time a task can be delayed while also considering your selected focus category.";
    }

    /** Percentages are derived from this class's own weight constants. */
    @Override
    public List<String> getHowItWorks() 
    {
        return List.of(
            "Critical tasks with no remaining slack are handled first.",
            "For other tasks, slack contributes " + asPercentage(URGENCY_WEIGHT) + " of the priority score.",
            "The selected focus category contributes " + asPercentage(FOCUS_WEIGHT) + "."
        );
    }

    private String asPercentage(double weight) 
    {
        return Math.round(weight * 100) + "%";
    }

    @Override
    public String getBestFor() 
    {
        return "Useful when you want to identify tasks that are running out of available time while still considering your current focus.";
    }

    @Override
    public boolean usesFocusCategory() 
    {
        return true;
    }

    @Override
    public List<String> getStrengths()
    {
        return List.of(
            "The only strategy that knows a task might not physically fit — a 3-hour task due in 3 hours is flagged critical, while a 5-minute task due in 3 hours is not. Earliest Deadline First and Weighted Focus treat both identically.",
            "A hard guarantee that focus can never bury a critical task — the critical tier sits above the weighted score rather than being blended into it.",
            "Properly normalised scoring — urgency and focus are both mapped to a 0-1 range before the "
                + asPercentage(URGENCY_WEIGHT) + "/" + asPercentage(FOCUS_WEIGHT) + " split, so the weights mean what they claim.",
            "Slack is duration-relative — the same 60 minutes of slack reads as tight on a 5-minute task and comfortable on a 5-hour one.",
            "The longest, fully deterministic tie-break chain of the four strategies — nothing falls through to arbitrary order."
        );
    }

    @Override
    public List<String> getLimitations()
    {
        return List.of(
            "Importance is almost entirely sacrificed — it's the last tie-break in the chain, so a low-importance critical task always outranks a high-importance comfortable one.",
            "Degrades when everything is overdue — once most tasks have zero or negative slack, the critical tier swallows the whole list and stops discriminating.",
            "The most clock-sensitive strategy — its ordering shifts as the reference time moves, so re-running it at a different hour can change the plan.",
            "The hardest of the four to explain in one sentence — duration-relative slack, clamped, weighted "
                + asPercentage(URGENCY_WEIGHT) + "/" + asPercentage(FOCUS_WEIGHT) + " within a two-tier split is real complexity to hand a user."
        );
    }

    @Override
    public String getTradeOff()
    {
        return "Protects work that's about to become infeasible — at the cost of importance almost never being the deciding factor.";
    }
}
