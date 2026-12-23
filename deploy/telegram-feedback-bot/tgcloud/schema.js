import { table, integer, text, index, sql } from 'sdk/db';

export const settings = table('settings', {
  key: text('key').primaryKey(),
  value: text('value').notNull(),
});

export const feedback = table('feedback', {
  id: integer('id').primaryKey({ autoIncrement: true }),
  kind: text('kind').notNull(),
  userId: integer('user_id'),
  username: text('username'),
  firstName: text('first_name'),
  title: text('title'),
  packageName: text('package_name'),
  source: text('source'),
  appVersion: text('app_version'),
  deviceInfo: text('device_info'),
  body: text('body'),
  status: text('status').notNull().default('new'),
  createdAt: integer('created_at').notNull().default(sql`(unixepoch())`),
}, (t) => ({
  statusCreatedIdx: index('idx_feedback_status_created').on(t.status, t.createdAt),
}));
