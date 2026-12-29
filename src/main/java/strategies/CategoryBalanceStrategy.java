package strategies;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

import models.Task;
import utils.Category;

/**
 * Balances tasks across categories using weighted round robin.
 * Critical tasks are always scheduled first.
 *
 * <p><b>Collaborators:</b> listed and constructed by {@code services.StrategyCatalog}; used by {@code services.Scheduler}.</p>
 */
public class CategoryBalanceStrategy implements SchedulingStrategy {
    private static final int FOCUS_CATEGORY_WEIGHT = 3;
    private static final int OTHER_CATEGORY_WEIGHT = 1;

    private Category focusMode;

    public CategoryBalanceStrategy(Category focusMode) {
        this.focusMode = focusMode;
    }

    public CategoryBalanceStrategy() {
        this.focusMode = Category.ACADEMIC;
    }

    @Override
    public List<Task> generateSchedule(List<Task> tasks, LocalDateTime referenceTime) {
        List<Task> critical = new ArrayList<>();
        Map<Category, Deque<Task>> nonCriticalByCategory = new EnumMap<>(Category.class);

        for (Task task : tasks) {
            if (isCritical(task, referenceTime)) {
                critical.add(task);
            } else {
                nonCriticalByCategory
                    .computeIfAbsent(task.getCategory(), category -> new ArrayDeque<>())
                    .add(task);
            }
        }

        critical.sort(Comparator.comparingLong(
            task -> calculateSlackMinutes(task, referenceTime)));

        for (Deque<Task> queue : nonCriticalByCategory.values()) {
            List<Task> sorted = new ArrayList<>(queue);
            sorted.sort(Comparator.comparingLong(
                task -> calculateSlackMinutes(task, referenceTime)));
            queue.clear();
            queue.addAll(sorted);
        }

        List<Task> schedule = new ArrayList<>(critical);
        schedule.addAll(weightedRoundRobin(nonCriticalByCategory));
        return schedule;
    }

    private boolean isCritical(Task task, LocalDateTime referenceTime) {
        return calculateSlackMinutes(task, referenceTime) <= 0;
    }

    private long calculateSlackMinutes(Task task, LocalDateTime referenceTime) {
        Duration remaining = Duration.between(referenceTime, task.getDeadline());
        return remaining.toMinutes() - task.getDurationMinutes();
    }

    private int weightFor(Category category) {
        return category == focusMode ? FOCUS_CATEGORY_WEIGHT : OTHER_CATEGORY_WEIGHT;
    }

    private List<Task> weightedRoundRobin(Map<Category, Deque<Task>> queuesByCategory) {
        List<Task> result = new ArrayList<>();
        Map<Category, Integer> currentValue = new EnumMap<>(Category.class);

        for (Category category : queuesByCategory.keySet()) {
            currentValue.put(category, 0);
        }

        while (!queuesByCategory.isEmpty()) {
            int totalActiveWeight = queuesByCategory.keySet()
                .stream()
                .mapToInt(this::weightFor)
                .sum();

            Category picked = null;
            int highestValue = Integer.MIN_VALUE;

            List<Category> activeCategories = new ArrayList<>(queuesByCategory.keySet());
            activeCategories.sort(Comparator.comparing(Enum::name));

            for (Category category : activeCategories) {
                int updated = currentValue.get(category) + weightFor(category);
                currentValue.put(category, updated);

                if (updated > highestValue) {
                    highestValue = updated;
                    picked = category;
                }
            }

            Deque<Task> queue = queuesByCategory.get(picked);
            result.add(queue.poll());
            currentValue.put(picked, currentValue.get(picked) - totalActiveWeight);

            if (queue.isEmpty()) {
                queuesByCategory.remove(picked);
                currentValue.remove(picked);
            }
        }

        return result;
    }

    public Category getFocusMode() {
        return focusMode;
    }

    public void setFocusMode(Category mode) {
        this.focusMode = mode;
    }

    @Override
    public String getStrategyName() {
        return "Category Balance";
    }

    @Override
    public String getStrategyId() {
        return "balance";
    }

    @Override
    public String getDescription() {
        return "Creates a more balanced schedule by distributing tasks across the different life categories.";
    }

    /** The weighting sentence is built from this class's own category weight constants. */
    @Override
    public List<String> getHowItWorks() {
        return List.of(
            "Critical tasks are scheduled first.",
            "Remaining tasks are grouped by category.",
            "Tasks are selected using a weighted round-robin approach.",
            "The selected focus category is weighted " + FOCUS_CATEGORY_WEIGHT + "x"
                + " against " + OTHER_CATEGORY_WEIGHT + "x for the other categories."
        );
    }

    @Override
    public String getBestFor() {
        return "Useful when you want to avoid spending the entire day on one category and maintain a more balanced plan.";
    }

    @Override
    public boolean usesFocusCategory() {
        return true;
    }

    @Override
    public List<String> getStrengths() {
        return List.of(
            "The only strategy that actively guards against one category swallowing the whole day — every category with pending work gets a turn, not just whichever scores highest.",
            "Still protects critical work first — the same zero-or-negative-slack check as Slack Focus runs before the round-robin even starts.",
            "Focus category isn't winner-takes-all — it's weighted " + FOCUS_CATEGORY_WEIGHT + "x more often in the rotation rather than scheduled exclusively, so other categories still appear.",
            "Deterministic round-robin — the same tasks and the same focus category always produce the same interleaving."
        );
    }

    @Override
    public List<String> getLimitations() {
        return List.of(
            "Deadline isn't a first-class signal outside the critical check — once a task is non-critical, its position depends on which category's turn it is, not how soon it's due, so two non-critical tasks with very different deadlines can land in either order.",
            "Effort and importance play no role in ordering non-critical tasks — only category, and (within a category) slack, matter.",
            "With only one or two categories actually represented in the task list, there is nothing left to balance against, and the strategy behaves close to a single weighted queue.",
            "The " + FOCUS_CATEGORY_WEIGHT + "x-versus-" + OTHER_CATEGORY_WEIGHT + "x rotation weight is fixed — there's no dial between a gentle nudge toward focus and focus dominating, unlike Weighted Focus's four independent weights."
        );
    }

    @Override
    public String getTradeOff() {
        return "Prioritises spreading attention across every life category — at the cost of deadline urgency and importance no longer deciding a non-critical task's position.";
    }
}
