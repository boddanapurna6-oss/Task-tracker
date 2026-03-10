#!/usr/bin/env node

/**
 * ╔══════════════════════════════════════════════════════╗
 * ║        Personal Task Tracker — Terminal Edition      ║
 * ║  DSA concepts: arrays, hash maps, queues, sorting    ║
 * ╚══════════════════════════════════════════════════════╝
 *
 * Run:  node task_tracker.js
 * Data: saved to  ./tracker_tasks.json  &  ./tracker_activity.json
 */

'use strict';

const fs       = require('fs');
const path     = require('path');
const readline = require('readline');

// ─── File paths ───────────────────────────────────────────────────────────────
const TASKS_FILE    = path.join(__dirname, 'tracker_tasks.json');
const ACTIVITY_FILE = path.join(__dirname, 'tracker_activity.json');
const MAX_ACTIVITY  = 300;   // bounded queue cap

// ─── Constants ────────────────────────────────────────────────────────────────
const STATUS_VALUES   = ['Pending', 'In Progress', 'Completed'];
const PRIORITY_VALUES = ['High', 'Medium', 'Low'];
const PRIORITY_RANK   = { High: 0, Medium: 1, Low: 2 };   // hash map for O(1) rank lookup

// ══════════════════════════════════════════════════════════════════════════════
//  SECTION 1 ─ Persistence helpers
// ══════════════════════════════════════════════════════════════════════════════

function loadJson(file, fallback) {
  try {
    if (!fs.existsSync(file)) return fallback;
    return JSON.parse(fs.readFileSync(file, 'utf8'));
  } catch {
    return fallback;
  }
}

function saveJson(file, value) {
  fs.writeFileSync(file, JSON.stringify(value, null, 2), 'utf8');
}

// ══════════════════════════════════════════════════════════════════════════════
//  SECTION 2 ─ Utility helpers
// ══════════════════════════════════════════════════════════════════════════════

function uid() {
  return `${Date.now()}_${Math.random().toString(36).slice(2, 8)}`;
}

function toDueISO(date, time) {
  const d = new Date(`${date}T${time}:00`);
  return isNaN(d.getTime()) ? null : d.toISOString();
}

function formatDateTime(iso) {
  const d = new Date(iso);
  return isNaN(d.getTime()) ? iso : d.toLocaleString();
}

function relativeTime(minutes) {
  if (minutes < 0)  return `⚠ OVERDUE by ${Math.abs(minutes)} min`;
  if (minutes < 60) return `due in ${minutes} min`;
  const h = Math.floor(minutes / 60);
  const d = Math.floor(h / 24);
  return d > 0 ? `due in ${d}d ${h % 24}h` : `due in ${h}h`;
}

// ══════════════════════════════════════════════════════════════════════════════
//  SECTION 3 ─ DSA: Filtering + multi-key sorting (Array operations)
//
//  Time:  O(n log n) for sort, O(n) for filter
//  Space: O(n) output copy
// ══════════════════════════════════════════════════════════════════════════════

function filteredTasks(taskList, filters = {}) {
  const search   = (filters.search   || '').toLowerCase();
  const status   = filters.status   || 'all';
  const priority = filters.priority || 'all';
  const sortBy   = filters.sortBy   || 'deadline';

  // O(n) linear scan + predicate short-circuit
  const out = taskList.filter((t) => {
    if (search && !t.title.toLowerCase().includes(search) &&
        !(t.notes || '').toLowerCase().includes(search)) return false;
    if (status   !== 'all' && t.status   !== status)   return false;
    if (priority !== 'all' && t.priority !== priority) return false;
    return true;
  });

  // Comparator-based sort — O(n log n)
  const comparators = {
    deadline : (a, b) => new Date(a.dueISO)   - new Date(b.dueISO),
    created  : (a, b) => b.createdAt           - a.createdAt,
    priority : (a, b) => PRIORITY_RANK[a.priority] - PRIORITY_RANK[b.priority],
  };
  out.sort(comparators[sortBy] || comparators.deadline);

  return out;
}

// ══════════════════════════════════════════════════════════════════════════════
//  SECTION 4 ─ DSA: Counting + percentage metrics (aggregation pass)
//
//  Time:  O(n)   — single pass with reduce
//  Space: O(1)   — fixed number of counters
// ══════════════════════════════════════════════════════════════════════════════

function statusMetrics(taskList) {
  const counts = taskList.reduce(
    (acc, t) => {
      if (t.status === 'Pending')     acc.pending++;
      else if (t.status === 'In Progress') acc.progress++;
      else if (t.status === 'Completed')   acc.completed++;
      return acc;
    },
    { pending: 0, progress: 0, completed: 0 }
  );

  const total = taskList.length;
  const pct   = (n) => (total ? Math.round((n / total) * 100) : 0);

  return {
    total,
    ...counts,
    pendingPct   : pct(counts.pending),
    progressPct  : pct(counts.progress),
    completedPct : pct(counts.completed),
  };
}

// ══════════════════════════════════════════════════════════════════════════════
//  SECTION 5 ─ DSA: Deadline proximity sort (map + sort + slice)
//
//  Time:  O(n log n)
//  Space: O(n)
// ══════════════════════════════════════════════════════════════════════════════

function upcomingDeadlines(taskList, now = Date.now(), limit = 8) {
  return taskList
    .filter((t) => t.status !== 'Completed')
    .map((t) => ({
      ...t,
      minutes: Math.floor((new Date(t.dueISO).getTime() - now) / 60000),
    }))
    .sort((a, b) => a.minutes - b.minutes)
    .slice(0, limit);            // O(1) after sort
}

// ══════════════════════════════════════════════════════════════════════════════
//  SECTION 6 ─ DSA: Calendar frequency map (hash map / bucket count)
//
//  Time:  O(n)   — one pass builds the map
//  Space: O(d)   — d = distinct days in month (≤ 31)
// ══════════════════════════════════════════════════════════════════════════════

function taskCountByDay(taskList, year, monthZeroBased) {
  const map = {};   // { day: count }
  for (const t of taskList) {
    const d = new Date(t.dueISO);
    if (d.getFullYear() === year && d.getMonth() === monthZeroBased) {
      const day = d.getDate();
      map[day] = (map[day] || 0) + 1;   // increment bucket
    }
  }
  return map;
}

// ══════════════════════════════════════════════════════════════════════════════
//  SECTION 7 ─ DSA: Bounded activity log (queue with a max-size cap)
//
//  Time:  O(1) amortized push; O(n) only when trimming — rare
//  Space: O(MAX_ACTIVITY) — stays bounded
// ══════════════════════════════════════════════════════════════════════════════

function addActivity(log, message, max = MAX_ACTIVITY) {
  const entry = `${new Date().toLocaleString()} — ${message}`;
  log.push(entry);                            // enqueue
  return log.length > max ? log.slice(-max) : log;  // trim oldest if over cap
}

// ══════════════════════════════════════════════════════════════════════════════
//  SECTION 8 ─ DSA: Binary search helper (task lookup by sorted ID array)
//
//  Used internally when looking up tasks after sort.
//  Time: O(log n) vs O(n) for linear scan
// ══════════════════════════════════════════════════════════════════════════════

function findTaskById(taskList, id) {
  // Linear scan (IDs are not sorted by value, just inserted order).
  // Binary search is shown below as a demonstration on a sorted snapshot.
  return taskList.find((t) => t.id === id) || null;
}

// Demo: binary search on a numerically sorted snapshot (e.g. createdAt order)
function binarySearchByCreatedAt(sortedTasks, target) {
  let lo = 0, hi = sortedTasks.length - 1;
  while (lo <= hi) {
    const mid = (lo + hi) >> 1;
    const v   = sortedTasks[mid].createdAt;
    if (v === target) return sortedTasks[mid];
    if (v  <  target) lo = mid + 1;
    else              hi = mid - 1;
  }
  return null;
}

// ══════════════════════════════════════════════════════════════════════════════
//  SECTION 9 ─ Display helpers
// ══════════════════════════════════════════════════════════════════════════════

const C = {
  reset  : '\x1b[0m',
  bold   : '\x1b[1m',
  cyan   : '\x1b[36m',
  yellow : '\x1b[33m',
  green  : '\x1b[32m',
  red    : '\x1b[31m',
  dim    : '\x1b[2m',
  magenta: '\x1b[35m',
};

function priorityColor(p) {
  return p === 'High' ? C.red : p === 'Medium' ? C.yellow : C.green;
}

function statusColor(s) {
  return s === 'Completed' ? C.green : s === 'In Progress' ? C.cyan : C.yellow;
}

function printTask(t) {
  const pc = priorityColor(t.priority);
  const sc = statusColor(t.status);
  console.log(
    `\n  ${C.bold}${C.cyan}[${t.id}]${C.reset} ${C.bold}${t.title}${C.reset}`
  );
  console.log(`  Due      : ${formatDateTime(t.dueISO)}`);
  console.log(`  Priority : ${pc}${t.priority}${C.reset}  Status: ${sc}${t.status}${C.reset}`);
  if (t.notes) console.log(`  Notes    : ${C.dim}${t.notes}${C.reset}`);
}

function printMetrics(m) {
  console.log(`\n${C.bold}  ── Task Metrics ──${C.reset}`);
  console.log(`  Total      : ${m.total}`);
  console.log(`  ${C.yellow}Pending    : ${m.pending} (${m.pendingPct}%)${C.reset}`);
  console.log(`  ${C.cyan}In Progress: ${m.progress} (${m.progressPct}%)${C.reset}`);
  console.log(`  ${C.green}Completed  : ${m.completed} (${m.completedPct}%)${C.reset}`);
}

function printHelp() {
  console.log(`
${C.bold}${C.cyan}Commands:${C.reset}
  help
  add
  list   [--search <text>] [--status Pending|"In Progress"|Completed|all]
         [--priority High|Medium|Low|all] [--sort deadline|created|priority]
  update <id>
  status <id> <Pending|"In Progress"|Completed>
  delete <id>
  clear-completed
  metrics
  upcoming [limit]
  calendar [year] [month 1-12]
  activity [limit]
  search   <text>
  export   [filepath]
  import   <filepath>
  exit
`);
}

// ══════════════════════════════════════════════════════════════════════════════
//  SECTION 10 ─ CLI argument parsing helpers
// ══════════════════════════════════════════════════════════════════════════════

function splitCommand(input) {
  const out = [];
  let cur = '', inQuote = false;
  for (const ch of input) {
    if (ch === '"') { inQuote = !inQuote; continue; }
    if (ch === ' ' && !inQuote) { if (cur) { out.push(cur); cur = ''; } }
    else cur += ch;
  }
  if (cur) out.push(cur);
  return out;
}

function parseFlags(parts) {
  const flags = {};
  for (let i = 0; i < parts.length; i++) {
    if (!parts[i].startsWith('--')) continue;
    const key  = parts[i].slice(2);
    const next = parts[i + 1];
    if (!next || next.startsWith('--')) flags[key] = true;
    else { flags[key] = next; i++; }
  }
  return flags;
}

// ══════════════════════════════════════════════════════════════════════════════
//  SECTION 11 ─ Main REPL loop
// ══════════════════════════════════════════════════════════════════════════════

async function run() {
  let tasks    = loadJson(TASKS_FILE,    []);
  let activity = loadJson(ACTIVITY_FILE, []);

  const rl  = readline.createInterface({ input: process.stdin, output: process.stdout });
  const ask = (q) => new Promise((res) => rl.question(q, (a) => res(a.trim())));

  function persist() {
    saveJson(TASKS_FILE,    tasks);
    saveJson(ACTIVITY_FILE, activity);
  }

  console.log(`\n${C.bold}${C.cyan}╔══════════════════════════════════════╗`);
  console.log(`║   Personal Task Tracker — Terminal   ║`);
  console.log(`╚══════════════════════════════════════╝${C.reset}`);
  printHelp();

  // ── REPL ──────────────────────────────────────────────────────────────────
  while (true) {
    const line  = await ask(`\n${C.cyan}tracker>${C.reset} `);
    if (!line) continue;

    const parts = splitCommand(line);
    const cmd   = parts[0].toLowerCase();

    // ── exit ────────────────────────────────────────────────────────────────
    if (cmd === 'exit' || cmd === 'quit') {
      console.log('Bye! 👋');
      rl.close();
      return;
    }

    // ── help ────────────────────────────────────────────────────────────────
    if (cmd === 'help') { printHelp(); continue; }

    // ── add ─────────────────────────────────────────────────────────────────
    if (cmd === 'add') {
      const title      = await ask('Title: ');
      const date       = await ask('Date (YYYY-MM-DD): ');
      const time       = await ask('Time (HH:MM 24h): ');
      const priorityIn = await ask('Priority (High/Medium/Low) [Medium]: ');
      const statusIn   = await ask('Status (Pending/In Progress/Completed) [Pending]: ');
      const notes      = await ask('Notes (optional): ');

      const dueISO = toDueISO(date, time);
      if (!title || !dueISO) { console.log(`${C.red}Invalid title / date / time.${C.reset}`); continue; }

      const task = {
        id         : uid(),
        title,
        dueISO,
        priority   : PRIORITY_VALUES.includes(priorityIn) ? priorityIn : 'Medium',
        status     : STATUS_VALUES.includes(statusIn)     ? statusIn   : 'Pending',
        notes,
        createdAt  : Date.now(),
        completedAt: statusIn === 'Completed' ? Date.now() : null,
      };

      tasks.push(task);
      activity = addActivity(activity, `Created task: "${title}"`);
      persist();
      console.log(`${C.green}✔ Task added (id: ${task.id})${C.reset}`);
      continue;
    }

    // ── list ────────────────────────────────────────────────────────────────
    if (cmd === 'list') {
      const flags = parseFlags(parts.slice(1));
      const list  = filteredTasks(tasks, {
        search  : flags.search   || '',
        status  : flags.status   || 'all',
        priority: flags.priority || 'all',
        sortBy  : flags.sort     || 'deadline',
      });

      if (!list.length) { console.log('No tasks found.'); continue; }
      list.forEach(printTask);
      console.log(`\n  ${C.dim}Total: ${list.length}${C.reset}`);
      continue;
    }

    // ── search (shorthand) ──────────────────────────────────────────────────
    if (cmd === 'search') {
      const q    = parts.slice(1).join(' ');
      const list = filteredTasks(tasks, { search: q });
      if (!list.length) { console.log('No matching tasks.'); continue; }
      list.forEach(printTask);
      continue;
    }

    // ── update ──────────────────────────────────────────────────────────────
    if (cmd === 'update') {
      const id   = parts[1];
      const task = id && findTaskById(tasks, id);
      if (!task) { console.log('Task not found.'); continue; }

      const old        = new Date(task.dueISO);
      const dateDefault= old.toISOString().slice(0, 10);
      const timeDefault= old.toISOString().slice(11, 16);

      const title    = await ask(`Title [${task.title}]: `);
      const date     = await ask(`Date   [${dateDefault}]: `);
      const time     = await ask(`Time   [${timeDefault}]: `);
      const priority = await ask(`Priority [${task.priority}]: `);
      const status   = await ask(`Status   [${task.status}]: `);
      const notes    = await ask(`Notes    [${task.notes || ''}]: `);

      const dueISO = toDueISO(date || dateDefault, time || timeDefault);
      if (!dueISO) { console.log(`${C.red}Invalid date/time.${C.reset}`); continue; }

      task.title      = title    || task.title;
      task.dueISO     = dueISO;
      task.priority   = PRIORITY_VALUES.includes(priority) ? priority : task.priority;
      task.status     = STATUS_VALUES.includes(status)     ? status   : task.status;
      task.notes      = notes    || task.notes;
      task.completedAt= task.status === 'Completed'
        ? (task.completedAt || Date.now()) : null;

      activity = addActivity(activity, `Updated task: "${task.title}"`);
      persist();
      console.log(`${C.green}✔ Task updated.${C.reset}`);
      continue;
    }

    // ── status ──────────────────────────────────────────────────────────────
    if (cmd === 'status') {
      const id         = parts[1];
      const nextStatus = parts.slice(2).join(' ');
      if (!id || !STATUS_VALUES.includes(nextStatus)) {
        console.log('Usage: status <id> <Pending|"In Progress"|Completed>'); continue;
      }
      const task = findTaskById(tasks, id);
      if (!task) { console.log('Task not found.'); continue; }

      task.status      = nextStatus;
      task.completedAt = nextStatus === 'Completed' ? (task.completedAt || Date.now()) : null;
      activity = addActivity(activity, `Status → "${nextStatus}": "${task.title}"`);
      persist();
      console.log(`${C.green}✔ Status updated to "${nextStatus}".${C.reset}`);
      continue;
    }

    // ── delete ──────────────────────────────────────────────────────────────
    if (cmd === 'delete') {
      const id   = parts[1];
      const task = id && findTaskById(tasks, id);
      if (!task) { console.log('Task not found.'); continue; }

      tasks    = tasks.filter((t) => t.id !== id);
      activity = addActivity(activity, `Deleted task: "${task.title}"`);
      persist();
      console.log(`${C.red}✔ Task deleted.${C.reset}`);
      continue;
    }

    // ── clear-completed ─────────────────────────────────────────────────────
    if (cmd === 'clear-completed') {
      const before = tasks.length;
      tasks        = tasks.filter((t) => t.status !== 'Completed');
      const removed= before - tasks.length;
      activity = addActivity(activity, `Cleared ${removed} completed task(s)`);
      persist();
      console.log(`${C.green}✔ Removed ${removed} completed task(s).${C.reset}`);
      continue;
    }

    // ── metrics ─────────────────────────────────────────────────────────────
    if (cmd === 'metrics') {
      printMetrics(statusMetrics(tasks));
      continue;
    }

    // ── upcoming ─────────────────────────────────────────────────────────────
    if (cmd === 'upcoming') {
      const limit = Math.abs(Number(parts[1]) || 8);
      const list  = upcomingDeadlines(tasks, Date.now(), limit);
      if (!list.length) { console.log('No upcoming active tasks.'); continue; }
      console.log(`\n${C.bold}  ── Upcoming Deadlines ──${C.reset}`);
      for (const t of list) {
        const tag = relativeTime(t.minutes);
        const pc  = priorityColor(t.priority);
        console.log(`  ${pc}[${t.priority}]${C.reset} ${t.title} — ${tag}`);
      }
      continue;
    }

    // ── calendar ─────────────────────────────────────────────────────────────
    if (cmd === 'calendar') {
      const now   = new Date();
      const year  = Number(parts[1] || now.getFullYear());
      const month = Number(parts[2] || now.getMonth() + 1);   // 1-based input

      if (!year || month < 1 || month > 12) {
        console.log('Usage: calendar [year] [month 1-12]'); continue;
      }

      const counts = taskCountByDay(tasks, year, month - 1);
      const keys   = Object.keys(counts).sort((a, b) => +a - +b);

      const label  = `${year}-${String(month).padStart(2, '0')}`;
      if (!keys.length) { console.log(`No tasks in ${label}.`); continue; }

      console.log(`\n${C.bold}  ── Calendar: ${label} ──${C.reset}`);
      for (const k of keys) {
        const bar = '█'.repeat(Math.min(counts[k], 20));
        console.log(`  Day ${String(k).padStart(2)} : ${C.cyan}${bar}${C.reset} ${counts[k]}`);
      }
      continue;
    }

    // ── activity ─────────────────────────────────────────────────────────────
    if (cmd === 'activity') {
      const limit = Math.abs(Number(parts[1]) || 20);
      const slice = activity.slice(-limit).reverse();
      if (!slice.length) { console.log('No activity yet.'); continue; }
      console.log(`\n${C.bold}  ── Activity Log (last ${slice.length}) ──${C.reset}`);
      slice.forEach((e) => console.log(`  ${C.dim}${e}${C.reset}`));
      continue;
    }

    // ── export ───────────────────────────────────────────────────────────────
    if (cmd === 'export') {
      const target = parts[1]
        ? path.resolve(parts[1])
        : path.join(__dirname, 'tracker_export.json');
      saveJson(target, { exportedAt: new Date().toISOString(), tasks });
      activity = addActivity(activity, `Exported to ${target}`);
      persist();
      console.log(`${C.green}✔ Exported to: ${target}${C.reset}`);
      continue;
    }

    // ── import ───────────────────────────────────────────────────────────────
    if (cmd === 'import') {
      const source = parts[1] ? path.resolve(parts[1]) : null;
      if (!source) { console.log('Usage: import <filepath>'); continue; }

      const payload = loadJson(source, null);
      if (!payload || !Array.isArray(payload.tasks)) {
        console.log(`${C.red}Invalid import file.${C.reset}`); continue;
      }

      tasks = payload.tasks.map((t) => ({
        id         : t.id       || uid(),
        title      : String(t.title    || 'Untitled'),
        dueISO     : String(t.dueISO   || new Date().toISOString()),
        priority   : PRIORITY_VALUES.includes(t.priority) ? t.priority : 'Medium',
        status     : STATUS_VALUES.includes(t.status)     ? t.status   : 'Pending',
        notes      : String(t.notes || ''),
        createdAt  : Number(t.createdAt)  || Date.now(),
        completedAt: t.completedAt ? Number(t.completedAt) : null,
      }));

      activity = addActivity(activity, `Imported ${tasks.length} task(s) from ${source}`);
      persist();
      console.log(`${C.green}✔ Imported ${tasks.length} task(s).${C.reset}`);
      continue;
    }

    console.log(`Unknown command. Type ${C.cyan}help${C.reset} for the list.`);
  }
}

run().catch((err) => {
  console.error('Fatal error:', err.message);
  process.exit(1);
});
