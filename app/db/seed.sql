USE student_activity_budget;

INSERT INTO organization (id, name) VALUES (1, '摄影协会')
ON DUPLICATE KEY UPDATE id = organization.id;

INSERT INTO activity (id, organization_id, name) VALUES (1, 1, '校园摄影展')
ON DUPLICATE KEY UPDATE id = activity.id;
