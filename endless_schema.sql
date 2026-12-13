-- ENDLESS MOBILE launcher tables (same as the launcher creates automatically in test mode).
-- Import this in your DB panel (phpMyAdmin) if your DB user has no CREATE permission.
CREATE TABLE IF NOT EXISTS endless_users (
  id INT UNSIGNED NOT NULL AUTO_INCREMENT PRIMARY KEY,
  email VARCHAR(190) NOT NULL,
  pass_hash VARCHAR(255) NOT NULL,
  token CHAR(64) NULL,
  created_at INT NOT NULL DEFAULT 0,
  UNIQUE KEY uq_email (email),
  KEY idx_token (token)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS endless_characters (
  id INT UNSIGNED NOT NULL AUTO_INCREMENT PRIMARY KEY,
  owner_id INT UNSIGNED NOT NULL,
  name VARCHAR(24) NOT NULL,
  sex TINYINT NOT NULL DEFAULT 1,
  skin SMALLINT NOT NULL DEFAULT 0,
  created_at INT NOT NULL DEFAULT 0,
  launch_ip VARCHAR(45) NULL,
  launch_until INT NOT NULL DEFAULT 0,      -- UNIX time; force.pwn compares it with gettime()
  spawn_choice TINYINT NOT NULL DEFAULT 0,  -- spawn point picked in the launcher: 1 faction 2 station 3 exit 4 apartment 5 house 6 family
  UNIQUE KEY uq_name (name),
  KEY idx_owner (owner_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS endless_server_status (
  id INT NOT NULL PRIMARY KEY,              -- same id as EndlessConfig.SERVERS
  online INT NOT NULL DEFAULT 0,
  max_players INT NOT NULL DEFAULT 0,
  updated_at INT NOT NULL DEFAULT 0         -- UNIX time, written every 30 s by Endless_ReportOnline
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

INSERT IGNORE INTO endless_server_status (id, online, max_players, updated_at) VALUES (1, 0, 1000, 0);

-- Spawn menu "Exit point": last outdoor position of each account (created automatically by the gamemode too)
CREATE TABLE IF NOT EXISTS `endless_lastpos` (
  `pid` INT NOT NULL PRIMARY KEY,
  `x` FLOAT NOT NULL,
  `y` FLOAT NOT NULL,
  `z` FLOAT NOT NULL,
  `a` FLOAT NOT NULL,
  `updated_at` INT NOT NULL DEFAULT 0
) ENGINE=InnoDB DEFAULT CHARSET=utf8;

-- Admin log + player reports (the gamemode now also creates these automatically on start)
CREATE TABLE IF NOT EXISTS `grp_log` (
  `id` INT NOT NULL AUTO_INCREMENT PRIMARY KEY,
  `admin_name` VARCHAR(24) NOT NULL DEFAULT '',
  `type` VARCHAR(144) NOT NULL DEFAULT '',
  `name` VARCHAR(24) NOT NULL DEFAULT '',
  `date` INT NOT NULL DEFAULT 0
) ENGINE=InnoDB DEFAULT CHARSET=utf8;

CREATE TABLE IF NOT EXISTS `reports_list` (
  `id` INT NOT NULL AUTO_INCREMENT PRIMARY KEY,
  `player_name` VARCHAR(24) NOT NULL DEFAULT '',
  `player_id` INT NOT NULL DEFAULT 0,
  `text` VARCHAR(144) NOT NULL DEFAULT '',
  `date` TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `status` INT NOT NULL DEFAULT 0,
  `admin` INT NOT NULL DEFAULT 0,
  `answer` VARCHAR(144) NOT NULL DEFAULT ''
) ENGINE=InnoDB DEFAULT CHARSET=utf8 AUTO_INCREMENT=1000;

-- upgrade an existing table (ignore "Duplicate column" if it is already there)
ALTER TABLE endless_characters ADD COLUMN spawn_choice TINYINT NOT NULL DEFAULT 0;

-- ENDLESS (redesign): age + origin from the "Create character" screen
ALTER TABLE endless_characters ADD COLUMN age TINYINT NOT NULL DEFAULT 18;
ALTER TABLE endless_characters ADD COLUMN origin TINYINT NOT NULL DEFAULT 0;

-- ENDLESS: player reports from the launcher (admins: /lreports /lreport /laccept /lreject in game)
CREATE TABLE IF NOT EXISTS endless_player_reports (
  id INT UNSIGNED NOT NULL AUTO_INCREMENT PRIMARY KEY, owner_id INT UNSIGNED NOT NULL, server_id INT NOT NULL DEFAULT 1,
  reporter VARCHAR(24) NOT NULL, violator VARCHAR(24) NOT NULL, rule VARCHAR(64) NOT NULL, description TEXT NOT NULL,
  proof VARCHAR(255) NOT NULL DEFAULT '', status TINYINT NOT NULL DEFAULT 0, punishment VARCHAR(64) NOT NULL DEFAULT '',
  answer VARCHAR(255) NOT NULL DEFAULT '', admin VARCHAR(24) NOT NULL DEFAULT '', created_at INT NOT NULL DEFAULT 0,
  updated_at INT NOT NULL DEFAULT 0, KEY idx_owner (owner_id), KEY idx_status (status)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- INFINIA tables (infinia_*) are created automatically by the app on first use (InfiniaDirectDb.kt).
