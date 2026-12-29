package strategies;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

import models.Task;


/**
 * Orders tasks strictly by deadline, the simpler, non-focus-aware scheduling strategy.
 *
 * <p><b>Collaborators:</b> listed and constructed by {@code services.StrategyCatalog}; used by {@code services.Scheduler}.</p>
 */
public class EarliestDeadlineFirstStrategy implements SchedulingStrategy {

    /**
     * Sorts by, in order: earliest deadline first, then (for ties) higher importance first, then (for further ties) shorter duration first.
     * {@code referenceTime} is unused by this strategy, deadline order doesn't depend on "now".
     */
    @Override
    public List<Task> generateSchedule(List<Task> tasks, LocalDateTime referenceTime) {

        // Create a copy so the original task list is not changed.
        List<Task> schedule = new ArrayList<>(tasks);

        // 1. Earliest deadline first.
        // 2. If deadlines are equal, higher importance first.
        // 3. If both are equal, shorter duration first.
        schedule.sort(
            Comparator
                .comparing(Task::getDeadline)
                .thenComparing(
                    Comparator.comparingInt(
                        (Task task) -> task.getImportance().getWeight()
                    ).reversed()
                )
                .thenComparingInt(Task::getDurationMinutes)
        );

        return schedule;
    }

    @Override
    public String getStrategyName(){
        return "Earliest Deadline First Strategy";
    }

    @Override
    public String getStrategyId() {
        return "deadline";
    }

    @Override
    public String getDescription() {
        return "Prioritises tasks according to their deadlines. The task with the earliest deadline is scheduled first.";
    }

    @Override
    public List<String> getHowItWorks() {
        return List.of(
            "Earlier deadlines are given priority.",
            "If deadlines are the same, the task with higher importance comes first.",
            "If they are still tied, the shorter task comes first."
        );
    }

    @Override
    public String getBestFor() {
        return "Useful when you have several deadlines and want to make sure urgent work is handled first.";
    }

    @Override
    public boolean usesFocusCategory() {
        return false;
    }

    @Override
    public List<String> getStrengths() {
        return List.of(
            "Minimises worst-case lateness — EDF is provably optimal for minimising the maximum lateness of any task on a single schedule.",
            "Explainable in one sentence: the soonest due date goes first.",
            "Stateless and deterministic — no focus mode or configuration, so the same tasks always produce the same order.",
            "Nothing to tune, and nothing to justify — there are no weights behind the ordering."
        );
    }

    @Override
    public List<String> getLimitations() {
        return List.of(
            "Importance is nearly dead as a factor — it only breaks an exact deadline tie, so a low-importance task due five minutes sooner always beats a high-importance task due five minutes later.",
            "No focus awareness at all — choosing a focus category changes nothing about the order.",
            "Blind to duration versus deadline — a short task due slightly sooner can displace a much longer task due slightly later, pushing the longer one past its own deadline.",
            "No sense of workload shape — several demanding tasks can end up scheduled back-to-back."
        );
    }

    @Override
    public String getTradeOff() {
        return "Prioritises deadline safety and predictability — at the cost of importance and focus never influencing the plan.";
    }
}
