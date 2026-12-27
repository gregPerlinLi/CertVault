-- The logo of the installation is stored as a data URL, which does not fit into 2000 characters

ALTER TABLE "system_setting" ALTER COLUMN setting_value SET DATA TYPE text;
