package com.paperx.deletion;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.sql.PreparedStatement;
import java.sql.Statement;
import java.sql.Types;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

@Repository
public class DeletionRepository {

    private final JdbcTemplate jdbcTemplate;

    public DeletionRepository(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    @Transactional
    public DeletionJob createJob(String targetType, Long targetId, Long requestedBy) {
        KeyHolder keyHolder = new GeneratedKeyHolder();
        jdbcTemplate.update(connection -> {
            PreparedStatement statement = connection.prepareStatement(
                    """
                            insert into deletion_jobs
                            (target_type, target_id, status, requested_by, started_at)
                            values (?, ?, ?, ?, current_timestamp)
                            """,
                    Statement.RETURN_GENERATED_KEYS);
            statement.setString(1, targetType);
            statement.setLong(2, targetId);
            statement.setString(3, DeletionStatus.RUNNING.name());
            statement.setLong(4, requestedBy);
            return statement;
        }, keyHolder);
        Number key = keyHolder.getKey();
        if (key == null) {
            throw new IllegalStateException("Deletion job id was not generated.");
        }
        return findJobById(key.longValue()).orElseThrow();
    }

    public Optional<DeletionJob> findJobById(Long id) {
        List<DeletionJob> jobs = jdbcTemplate.query(
                "select id, target_type, target_id, status, requested_by, started_at, finished_at from deletion_jobs where id = ?",
                (rs, rowNum) -> new DeletionJob(
                        rs.getLong("id"),
                        rs.getString("target_type"),
                        rs.getLong("target_id"),
                        rs.getString("status"),
                        rs.getLong("requested_by"),
                        rs.getTimestamp("started_at").toInstant(),
                        rs.getTimestamp("finished_at") == null ? null : rs.getTimestamp("finished_at").toInstant()
                ),
                id);
        return jobs.stream().findFirst();
    }

    public Optional<DeletionJob> findLatestJobByTarget(String targetType, Long targetId) {
        List<DeletionJob> jobs = jdbcTemplate.query(
                "select id, target_type, target_id, status, requested_by, started_at, finished_at from deletion_jobs where target_type = ? and target_id = ? order by id desc limit 1",
                (rs, rowNum) -> new DeletionJob(
                        rs.getLong("id"),
                        rs.getString("target_type"),
                        rs.getLong("target_id"),
                        rs.getString("status"),
                        rs.getLong("requested_by"),
                        rs.getTimestamp("started_at").toInstant(),
                        rs.getTimestamp("finished_at") == null ? null : rs.getTimestamp("finished_at").toInstant()
                ),
                targetType, targetId);
        return jobs.stream().findFirst();
    }

    public Optional<DeletionJob> findLatestJobByTargetAndRequestedBy(
            String targetType, Long targetId, Long requestedBy) {
        List<DeletionJob> jobs = jdbcTemplate.query(
                "select id, target_type, target_id, status, requested_by, started_at, finished_at " +
                        "from deletion_jobs where target_type = ? and target_id = ? and requested_by = ? " +
                        "order by id desc limit 1",
                (rs, rowNum) -> new DeletionJob(
                        rs.getLong("id"),
                        rs.getString("target_type"),
                        rs.getLong("target_id"),
                        rs.getString("status"),
                        rs.getLong("requested_by"),
                        rs.getTimestamp("started_at").toInstant(),
                        rs.getTimestamp("finished_at") == null ? null : rs.getTimestamp("finished_at").toInstant()
                ),
                targetType, targetId, requestedBy);
        return jobs.stream().findFirst();
    }

    public Optional<DeletionJob> findActiveJobByTarget(String targetType, Long targetId) {
        List<DeletionJob> jobs = jdbcTemplate.query(
                "select id, target_type, target_id, status, requested_by, started_at, finished_at from deletion_jobs where target_type = ? and target_id = ? and status in (?, ?) order by id desc",
                (rs, rowNum) -> new DeletionJob(
                        rs.getLong("id"),
                        rs.getString("target_type"),
                        rs.getLong("target_id"),
                        rs.getString("status"),
                        rs.getLong("requested_by"),
                        rs.getTimestamp("started_at").toInstant(),
                        rs.getTimestamp("finished_at") == null ? null : rs.getTimestamp("finished_at").toInstant()
                ),
                targetType, targetId, DeletionStatus.PENDING.name(), DeletionStatus.RUNNING.name());
        return jobs.stream().findFirst();
    }

    public void updateJobStatus(Long id, DeletionStatus status) {
        jdbcTemplate.update(
                "update deletion_jobs set status = ?, finished_at = case when ? in (?, ?, ?) then current_timestamp else finished_at end where id = ?",
                status.name(), status.name(),
                DeletionStatus.COMPLETED.name(), DeletionStatus.FAILED.name(), DeletionStatus.PARTIAL.name(),
                id);
    }

    public DeletionCheck recordCheck(Long jobId, DeletionComponent component, String targetKey) {
        KeyHolder keyHolder = new GeneratedKeyHolder();
        jdbcTemplate.update(connection -> {
            PreparedStatement statement = connection.prepareStatement(
                    """
                            insert into deletion_checks
                            (job_id, component, target_key, deleted)
                            values (?, ?, ?, false)
                            """,
                    Statement.RETURN_GENERATED_KEYS);
            statement.setLong(1, jobId);
            statement.setString(2, component.name());
            statement.setString(3, targetKey);
            return statement;
        }, keyHolder);
        Number key = keyHolder.getKey();
        if (key == null) {
            throw new IllegalStateException("Deletion check id was not generated.");
        }
        return findCheckById(key.longValue());
    }

    public DeletionCheck findCheckById(Long id) {
        return jdbcTemplate.queryForObject(
                "select id, job_id, component, target_key, deleted, checked_at, error_message from deletion_checks where id = ?",
                (rs, rowNum) -> new DeletionCheck(
                        rs.getLong("id"),
                        rs.getLong("job_id"),
                        rs.getString("component"),
                        rs.getString("target_key"),
                        rs.getBoolean("deleted"),
                        rs.getTimestamp("checked_at") == null ? null : rs.getTimestamp("checked_at").toInstant(),
                        rs.getString("error_message")
                ),
                id);
    }

    public Optional<DeletionCheck> findCheck(
            Long jobId, DeletionComponent component, String targetKey) {
        return jdbcTemplate.query(
                "select id, job_id, component, target_key, deleted, checked_at, error_message " +
                        "from deletion_checks where job_id = ? and component = ? and target_key = ?",
                (rs, rowNum) -> new DeletionCheck(
                        rs.getLong("id"),
                        rs.getLong("job_id"),
                        rs.getString("component"),
                        rs.getString("target_key"),
                        rs.getBoolean("deleted"),
                        rs.getTimestamp("checked_at") == null ? null : rs.getTimestamp("checked_at").toInstant(),
                        rs.getString("error_message")
                ),
                jobId, component.name(), targetKey).stream().findFirst();
    }

    public List<DeletionCheck> findChecksByJobId(Long jobId) {
        return jdbcTemplate.query(
                "select id, job_id, component, target_key, deleted, checked_at, error_message from deletion_checks where job_id = ? order by id",
                (rs, rowNum) -> new DeletionCheck(
                        rs.getLong("id"),
                        rs.getLong("job_id"),
                        rs.getString("component"),
                        rs.getString("target_key"),
                        rs.getBoolean("deleted"),
                        rs.getTimestamp("checked_at") == null ? null : rs.getTimestamp("checked_at").toInstant(),
                        rs.getString("error_message")
                ),
                jobId);
    }

    public void markCheckDeleted(Long id, String errorMessage) {
        if (errorMessage == null) {
            jdbcTemplate.update(
                    "update deletion_checks set deleted = true, checked_at = current_timestamp, error_message = null where id = ?",
                    id);
        } else {
            jdbcTemplate.update(
                    "update deletion_checks set deleted = false, checked_at = current_timestamp, error_message = ? where id = ?",
                    errorMessage, id);
        }
    }
}
