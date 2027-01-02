ALTER TABLE app_user
  ADD display_name VARCHAR(64) NOT NULL DEFAULT '',
  ADD email VARCHAR(128),
  ADD enabled BOOLEAN NOT NULL DEFAULT TRUE,
  ADD auth_version INT NOT NULL DEFAULT 0,
  ADD must_change BOOLEAN NOT NULL DEFAULT FALSE;
UPDATE app_user SET display_name=username;
ALTER TABLE teaching_class
  ADD teacher_id BIGINT,
  ADD major VARCHAR(64) NOT NULL DEFAULT '',
  ADD created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
  ADD FOREIGN KEY (teacher_id) REFERENCES app_user(id);