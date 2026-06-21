package com.aiceo.ism.scan;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.OffsetDateTime;
import java.util.Optional;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class ScanJobRepository {
    private final JdbcTemplate jdbcTemplate;
    private final ScanPersistenceService scanPersistenceService;

    public ScanJobRepository(JdbcTemplate jdbcTemplate, ScanPersistenceService scanPersistenceService) {
        this.jdbcTemplate = jdbcTemplate;
        this.scanPersistenceService = scanPersistenceService;
    }

    public void insert(ScanJobStatus status) {
        jdbcTemplate.update("""
                INSERT INTO scan_jobs (
                    job_id, status, message, progress_percent, command, result_limit,
                    scan_id, error, created_at, started_at, completed_at, updated_at
                )
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """,
                status.jobId(),
                status.status(),
                status.message(),
                status.progressPercent(),
                status.command(),
                status.resultLimit(),
                status.scanId(),
                status.error(),
                status.createdAt(),
                status.startedAt(),
                status.completedAt(),
                OffsetDateTime.now()
        );
    }

    public void update(ScanJobStatus status) {
        jdbcTemplate.update("""
                UPDATE scan_jobs
                SET status = ?,
                    message = ?,
                    progress_percent = ?,
                    command = ?,
                    result_limit = ?,
                    scan_id = ?,
                    error = ?,
                    started_at = ?,
                    completed_at = ?,
                    updated_at = ?
                WHERE job_id = ?
                """,
                status.status(),
                status.message(),
                status.progressPercent(),
                status.command(),
                status.resultLimit(),
                status.scanId(),
                status.error(),
                status.startedAt(),
                status.completedAt(),
                OffsetDateTime.now(),
                status.jobId()
        );
    }

    public Optional<ScanJobStatus> find(String jobId) {
        return jdbcTemplate.query("""
                SELECT job_id, status, message, progress_percent, command, result_limit,
                       scan_id, error, created_at, started_at, completed_at
                FROM scan_jobs
                WHERE job_id = ?
                """, (resultSet, rowNumber) -> map(resultSet), jobId).stream().findFirst();
    }

    public Optional<ScanJobStatus> activeJob() {
        return jdbcTemplate.query("""
                SELECT job_id, status, message, progress_percent, command, result_limit,
                       scan_id, error, created_at, started_at, completed_at
                FROM scan_jobs
                WHERE status IN ('queued', 'running')
                ORDER BY created_at ASC
                LIMIT 1
                """, (resultSet, rowNumber) -> map(resultSet)).stream().findFirst();
    }

    public void failInterruptedJobs() {
        OffsetDateTime now = OffsetDateTime.now();
        jdbcTemplate.update("""
                UPDATE scan_jobs
                SET status = 'failed',
                    message = 'Scan interrupted before completion.',
                    error = 'Backend restarted before this scan completed.',
                    completed_at = ?,
                    updated_at = ?
                WHERE status IN ('queued', 'running')
                """, now, now);
    }

    private ScanJobStatus map(ResultSet resultSet) throws SQLException {
        String scanId = resultSet.getString("scan_id");
        ScanResult result = scanId == null ? null : scanPersistenceService.findResult(scanId).orElse(null);
        return new ScanJobStatus(
                resultSet.getString("job_id"),
                resultSet.getString("status"),
                resultSet.getString("message"),
                resultSet.getInt("progress_percent"),
                resultSet.getString("command"),
                resultSet.getInt("result_limit"),
                scanId,
                result,
                resultSet.getString("error"),
                resultSet.getObject("created_at", OffsetDateTime.class),
                resultSet.getObject("started_at", OffsetDateTime.class),
                resultSet.getObject("completed_at", OffsetDateTime.class)
        );
    }
}
