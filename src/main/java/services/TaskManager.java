package services;

import java.time.LocalDateTime;
import java.util.List;

import models.Task;
import repositories.TaskDB;
import utils.Category;
import utils.TaskStatus;
import utils.Weights;



/**
 * Validates and coordinates all {@link Task} CRUD operations on behalf of the controllers, delegating actual storage to {@link TaskDB}.
 *
 * <p>This is the only class controllers should go through to create, read, update, or delete tasks — it's the layer that guarantees a task
 * can never be persisted with a null/blank required field, a non-positive duration, or a deadline in the past.</p>
 *
 * <p><b>Collaborators:</b> a single shared instance is created in {@code api.Application}; wraps one {@link TaskDB}; called by
 * {@code api.ApiHandler} and {@code services.ScheduleService}.</p>
 */
public class TaskManager 
{
    private final TaskDB taskDB;

    /**
     * @param taskDB the store to delegate persistence to (injected rather
     *               than constructed here, so a test double can be swapped
     *               in for unit tests)
     */
    public TaskManager(TaskDB taskDB) 
    {
        // not full dependancy, TaskDB already exists and gets shared; for unit testing swap in a fake db here
        this.taskDB = taskDB;
    }

    /** Convenience constructor for production use: creates and owns its own {@link TaskDB} backed by the shared SQLite database. */
    public TaskManager(){
        this.taskDB = new TaskDB();
    }



    /**
     * Validates the given fields, builds a new {@link Task} owned by {@code userId}, and persists it.
     *
     * @param userId          the ID of the {@code models.User} this task belongs to
     * @param title           short display name
     * @param description     longer free-text description
     * @param category        which {@link Category} the task belongs to
     * @param deadline        must not be null or in the past
     * @param durationMinutes must be positive
     * @param effort          how much effort the task takes
     * @param importance      how important the task is
     * @return the newly created, already-persisted task
     * @throws IllegalArgumentException if any field fails validation (see {@link #validateDeadline} / {@link #validateTaskFields})
     */
    public Task createTask(String userId, String title, String description, Category category, LocalDateTime deadline, int durationMinutes, Weights importance, Weights effort) 
    {
        return createTask(userId, title, description, category, deadline, durationMinutes, importance, effort, null);
    }

    /**
     * Same as {@link #createTask(String, String, String, Category, LocalDateTime, int, Weights, Weights)}, optionally pinning the
     * task to one day (see {@link Task#getPinnedDate()}).
     */
    public Task createTask(String userId, String title, String description, Category category, LocalDateTime deadline, int durationMinutes, Weights importance, Weights effort, java.time.LocalDate pinnedDate) 
    {
        validateDeadline(deadline);
        validateTaskFields(title, category, durationMinutes, effort, importance);
        // Task's constructor takes (importance, effort) in that order — passing them the other way
        // round silently stored every task with its importance and effort swapped.
        Task task = new Task(userId, title.trim(), description, category, deadline, durationMinutes, importance, effort);
        task.setPinnedDate(pinnedDate);
        taskDB.add(task);
        return task;
    }


    /**
     * @param id     the task ID to look up
     * @param userId the ID of the user who must own that task
     * @return the matching task, or {@code null} if none exists for that user
     */
    public Task getTaskById(String id, String userId) 
    {
    return taskDB.findById(id, userId);
    }


    /**
     * Re-validates an already-modified task (deadline and required fields) and persists the change.
     * The task's owner never changes — it's whatever {@code task.getUserId()} already was when it was
     * fetched via {@link #getTaskById(String, String)}.
     *
     * @param task the task to save, with its fields already updated by the caller
     * @throws IllegalArgumentException if any field fails validation
     */
    public void updateTask(Task task, LocalDateTime previousDeadline) 
    {
        // Only a deadline the user actually changed has to be in the future. Otherwise a task whose
        // deadline has already passed could never be edited (e.g. to extend it or fix a typo).
        if (task.getDeadline() == null || !task.getDeadline().equals(previousDeadline)) {
            validateDeadline(task.getDeadline());
        }
        validateTaskFields(task.getTitle(), task.getCategory(), task.getDurationMinutes(), task.getEffort(), task.getImportance());
        taskDB.update(task);
    }

    /**
     * Marks a task as done. No other field is validated, so an overdue task can still be completed.
     *
     * @return the updated task
     * @throws java.util.NoSuchElementException if the task doesn't exist for this user
     */
    public Task completeTask(String id, String userId)
    {
        return setStatus(id, userId, TaskStatus.DONE);
    }

    /** Moves a completed task back to {@link TaskStatus#TO_DO}. */
    public Task reopenTask(String id, String userId)
    {
        return setStatus(id, userId, TaskStatus.TO_DO);
    }

    /**
     * Sets any status directly (To do / In progress / Done).
     *
     * @throws java.util.NoSuchElementException if the task doesn't exist for this user
     */
    public Task changeStatus(String id, String userId, TaskStatus status)
    {
        if (status == null) throw new IllegalArgumentException("Please choose a status.");
        return setStatus(id, userId, status);
    }

    private Task setStatus(String id, String userId, TaskStatus status)
    {
        Task task = taskDB.findById(id, userId);
        if (task == null) {
            throw new java.util.NoSuchElementException("That task no longer exists.");
        }
        task.setStatus(status);
        taskDB.update(task);
        return task;
    }


    /**
     * @param id     the ID of the task to delete
     * @param userId the ID of the user who must own that task
     */
    public void deleteTask(String id, String userId) 
    {
        taskDB.remove(id, userId);
    }


    /**
     * @param userId the ID of the user whose tasks should be returned
     * @return every task owned by that user, as a fresh list (see {@link TaskDB#findAll(String)})
     */
    public List<Task> getAllTasks(String userId) 
    {
        return taskDB.findAll(userId);
    }


    
    /**
     * helper which helps reject past deadlines
     * 
     * @param deadline the deadline to check
     * @throws IllegalArgumentException if {@code deadline} is {@code null} or before the current time
     */
    private void validateDeadline(LocalDateTime deadline) 
    {
        if (deadline == null) 
        {
            throw new IllegalArgumentException("Please choose a deadline date and time.");
        }
        if (deadline.isBefore(LocalDateTime.now())) 
        {
            throw new IllegalArgumentException("The deadline can't be in the past. Please choose a future date and time.");
        }
    }


    
    /**
     * Checks the remaining required fields (everything except deadline, which {@link #validateDeadline} covers separately).
     *
     * @throws IllegalArgumentException if title is null/blank, category is
     *         null, duration isn't positive, or either weight is null
     */
    private void validateTaskFields(String title, Category category, int durationMinutes, Weights effort, Weights importance) {
    if (title == null || title.isBlank()) 
    {
        throw new IllegalArgumentException("Please give the task a name.");
    }
    if (category == null) 
    {
        throw new IllegalArgumentException("Please choose a category.");
    }
    if (durationMinutes <= 0) 
    {
        throw new IllegalArgumentException("Duration must be at least 1 minute.");
    }
    if (effort == null)
    {
        throw new IllegalArgumentException("Please choose an effort level.");
    }

    if (importance == null)
    {
        throw new IllegalArgumentException("Please choose an importance level.");
    }
}

    
}
