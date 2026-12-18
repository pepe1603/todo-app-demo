-- Vista de tareas con campos calculados (días restantes, vencida, días de retraso).
-- Los días se castean a INTEGER porque EXTRACT devuelve NUMERIC y la entidad
-- TaskDetailView espera Integer.

CREATE OR REPLACE VIEW v_task_details AS
SELECT
    t.id,
    t.title,
    t.description,
    t.status,
    t.created_at,
    t.due_date,
    t.completed_at,
    t.user_id,
    u.email     AS user_email,
    u.full_name AS user_full_name,
    CASE
        WHEN t.due_date IS NULL THEN NULL
        WHEN t.status = 'COMPLETED' THEN NULL
        ELSE EXTRACT(DAY FROM (t.due_date - CURRENT_DATE))::INTEGER
    END AS days_remaining,
    CASE
        WHEN t.due_date IS NULL THEN FALSE
        WHEN t.status = 'COMPLETED' THEN FALSE
        WHEN t.due_date < CURRENT_DATE THEN TRUE
        ELSE FALSE
    END AS is_overdue,
    CASE
        WHEN t.due_date IS NULL THEN NULL
        WHEN t.status = 'COMPLETED' THEN NULL
        WHEN t.due_date < CURRENT_DATE THEN EXTRACT(DAY FROM (CURRENT_DATE - t.due_date))::INTEGER
        ELSE 0
    END AS days_overdue
FROM tasks t
INNER JOIN users u ON t.user_id = u.id;
