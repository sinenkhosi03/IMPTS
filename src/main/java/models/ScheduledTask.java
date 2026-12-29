package models;

import java.time.Duration;
import java.time.LocalDateTime;


/**
 * Represents one task after the scheduler has assigned a start and end time.
 *
 * <p>A {@code ScheduledTask} pairs an existing {@link Task} with the concrete {@code startTime}/{@code endTime} window
 * {@code services.Scheduler} placed it in. It also knows how to evaluate itself against the underlying task's
 * deadline, which is what lets {@link Schedule} report deadline clashes without re-implementing that logic.</p>
 *
 * <p><b>Collaborators:</b> created by {@code services.Scheduler} (and {@code services.ScheduleService} for tasks added to a
 * specific day); held in a list inside {@link Schedule}; saved and read back by {@code repositories.ScheduleDB}; serialised for
 * the UI by {@code api.ApiHandler}.</p>
 */
public class ScheduledTask {

  private final Task task;
  private final LocalDateTime startTime;
  private final LocalDateTime endTime;


  /**
   * @param task      the underlying task being scheduled
   * @param startTime the time the scheduler assigned this task to begin
   * @param endTime   the time the scheduler assigned this task to finish
   */
  public ScheduledTask(Task task, LocalDateTime startTime, LocalDateTime endTime) {
    this.task = task;
    this.startTime = startTime;
    this.endTime = endTime;
  }

  public Task getTask() {
    return task;
  }

  public LocalDateTime getStartTime() {
    return startTime;
  }

  public LocalDateTime getEndTime() {
    return endTime;
  }


  /**
   * @return the length of this slot in minutes. For a normal task this equals the task's duration; for a long task that the
   *         scheduler split across several days it is just this day's part, so totals never double-count.
   */
  public int getDurationMinutes() {
    return (int) Duration.between(startTime, endTime).toMinutes();
  }

  /**
   * True when the task finishes after its deadline.
   */
  public boolean hasDeadlineClash() {
    return endTime.isAfter(task.getDeadline());
  }

  /**
   * Number of minutes between the task's end time and its deadline.
   *
   * Positive = completed before deadline.
   * Zero     = completes exactly at deadline.
   * Negative = finishes after deadline.
   */
  public long getDeadlineSlackMinutes() {
    return Duration.between(endTime, task.getDeadline()).toMinutes();
  }

  @Override
  public String toString(){
    String taskString = this.task.getTitle()+" | Category: " + this.task.getCategory()+ " | Deadline: " + this.task.getDeadline() + " | Start Time: " + this.startTime + " | End Time:" + this.endTime;

    return taskString;
  }
}