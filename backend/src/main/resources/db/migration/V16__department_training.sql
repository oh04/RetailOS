CREATE TABLE department_training (
 user_id BIGINT NOT NULL REFERENCES app_users(id) ON DELETE CASCADE,
 department_id BIGINT NOT NULL REFERENCES departments(id) ON DELETE CASCADE,
 PRIMARY KEY(user_id,department_id)
);
-- Existing department membership is not proof of training. Supervisors record verified skills.
