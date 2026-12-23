import { createGateway } from './gateway-http.mjs';
import { createAccess, consume } from './access.mjs';
import { createWebSearch } from './web-search.mjs';
import { shutdown } from './lifecycle.mjs';

const {
  GATEWAY_TOKEN, GATEWAY_ACCOUNTS, DATABASE_URL, OPENAI_API_KEY, OPENAI_MODEL,
  PORT = '8080', HOST = '127.0.0.1'
} = process.env;
// الربط العام يعرّض رموز Bearer والمحتوى بنص واضح؛ لا يُسمح به إلا صراحةً
// مع وكيل عكسي يُنهي TLS أمام الخدمة (في Docker يقيّد compose جهة المضيف).
const LOCAL_HOSTS = new Set(['127.0.0.1', '::1', 'localhost']);
if (!LOCAL_HOSTS.has(HOST) && process.env.GATEWAY_ALLOW_PUBLIC_BIND !== '1') {
  throw new Error('Refusing non-local HOST without GATEWAY_ALLOW_PUBLIC_BIND=1 (terminate TLS in a reverse proxy first)');
}
if (!OPENAI_API_KEY || !OPENAI_MODEL) throw new Error('Configure OPENAI_API_KEY and OPENAI_MODEL');
const authenticate = createAccess(GATEWAY_ACCOUNTS, GATEWAY_TOKEN);
// مجمع اتصالات واحد لكل خدمات قاعدة البيانات (مرحلة 6).
const pool = DATABASE_URL ? (await import('./db.mjs')).createPool(DATABASE_URL) : null;
const takeQuota = DATABASE_URL
  ? (await import('./shared-quota.mjs')).createSharedQuota(DATABASE_URL, { pool })
  : consume;
const jobs = DATABASE_URL && process.env.ENABLE_JOBS === '1'
  ? (await import('./jobs.mjs')).createJobs(DATABASE_URL, { pool }) : null;
const usageModule = DATABASE_URL && process.env.ENABLE_USAGE === '1' ? await import('./usage.mjs') : null;
const usage = usageModule?.createUsage(DATABASE_URL, { pool });
const storyModule = DATABASE_URL && process.env.ENABLE_STORY_INDEX === '1' ? await import('./story.mjs') : null;
const story = storyModule?.createStory(DATABASE_URL, OPENAI_API_KEY, { pool });
const billingModule = process.env.ENABLE_BILLING === '1' ? await import('./billing.mjs') : null;
if (billingModule && !DATABASE_URL) throw new Error('Billing requires DATABASE_URL');
const billing = billingModule?.createBilling(
  DATABASE_URL, process.env.STRIPE_SECRET_KEY, process.env.STRIPE_CUSTOMERS, { pool }
);
const webSearch = process.env.ENABLE_WEB_SEARCH === '1' ? createWebSearch(process.env.BRAVE_SEARCH_API_KEY) : null;

// فحوص الجاهزية لا تُفصح عن قيم الإعدادات؛ تُرجع أسماء الفحوص وحالاتها فقط.
const readiness = [
  { name: 'provider', check: () => Boolean(process.env.OPENAI_API_KEY && process.env.OPENAI_MODEL) }
];
if (DATABASE_URL && typeof takeQuota.ready === 'function') {
  readiness.push({ name: 'quota_database', check: takeQuota.ready });
}

const server = createGateway({
  authenticate, takeQuota, jobs, usage, story, storyModule, billing, webSearch,
  openAiModel: OPENAI_MODEL, readiness
});

server.listen(Number(PORT), HOST, () => {
  console.log(JSON.stringify({
    level: 'info', event: 'listening', host: HOST, port: Number(PORT),
    features: {
      accounts: Boolean(GATEWAY_ACCOUNTS), sharedQuota: Boolean(DATABASE_URL),
      jobs: Boolean(jobs), usage: Boolean(usage), storyIndex: Boolean(story),
      billing: Boolean(billing), webSearch: Boolean(webSearch)
    }
  }));
});

shutdown(server);
