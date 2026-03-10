import java.io.*;
import java.nio.file.*;
import java.time.*;
import java.time.format.*;
import java.util.*;
import java.util.stream.*;

/**
 * ============================================================
 *   Personal Task Tracker - Terminal Edition (Java)
 *   DSA concepts: arrays, hash maps, queues, sorting
 * ============================================================
 *
 * Compile:  javac TaskTracker.java
 * Run:      java TaskTracker
 * Data:     saved to ./tracker_tasks.json  &  ./tracker_activity.json
 */
public class TaskTracker {

    // ── File paths ──────────────────────────────────────────────────────────
    static final String TASKS_FILE    = "tracker_tasks.json";
    static final String ACTIVITY_FILE = "tracker_activity.json";
    static final int    MAX_ACTIVITY  = 300;

    // ── Constants ───────────────────────────────────────────────────────────
    static final List<String> STATUS_VALUES   = List.of("Pending", "In Progress", "Completed");
    static final List<String> PRIORITY_VALUES = List.of("High", "Medium", "Low");
    static final Map<String, Integer> PRIORITY_RANK = Map.of(
        "High", 0, "Medium", 1, "Low", 2
    );

    // ── ANSI color codes ────────────────────────────────────────────────────
    static final String RESET   = "\u001B[0m";
    static final String BOLD    = "\u001B[1m";
    static final String CYAN    = "\u001B[36m";
    static final String YELLOW  = "\u001B[33m";
    static final String GREEN   = "\u001B[32m";
    static final String RED     = "\u001B[31m";
    static final String DIM     = "\u001B[2m";
    static final String MAGENTA = "\u001B[35m";

    // ========================================================================
    //  Task model
    // ========================================================================
    static class Task {
        String  id;
        String  title;
        String  dueISO;
        String  priority;
        String  status;
        String  notes;
        long    createdAt;
        long    completedAt;  // 0 means null

        Task() {}

        Task(String id, String title, String dueISO,
             String priority, String status, String notes, long createdAt) {
            this.id          = id;
            this.title       = title;
            this.dueISO      = dueISO;
            this.priority    = priority;
            this.status      = status;
            this.notes       = notes;
            this.createdAt   = createdAt;
            this.completedAt = 0;
        }
    }

    // ========================================================================
    //  SECTION 1 - Persistence helpers  (minimal hand-rolled JSON)
    // ========================================================================

    static List<Task> loadTasks() {
        try {
            String raw = Files.readString(Path.of(TASKS_FILE));
            return parseTasks(raw);
        } catch (Exception e) {
            return new ArrayList<>();
        }
    }

    static List<String> loadActivity() {
        try {
            String raw = Files.readString(Path.of(ACTIVITY_FILE));
            List<String> out = new ArrayList<>();
            // Simple line array parse: ["line1","line2",...]
            raw = raw.trim();
            if (raw.startsWith("[")) raw = raw.substring(1);
            if (raw.endsWith("]"))   raw = raw.substring(0, raw.length() - 1);
            for (String part : splitJsonArray(raw)) {
                String s = part.trim().replaceAll("^\"|\"$", "")
                               .replace("\\\"", "\"").replace("\\n", "\n");
                if (!s.isEmpty()) out.add(s);
            }
            return out;
        } catch (Exception e) {
            return new ArrayList<>();
        }
    }

    static void saveTasks(List<Task> tasks) {
        try {
            StringBuilder sb = new StringBuilder("[\n");
            for (int i = 0; i < tasks.size(); i++) {
                sb.append(taskToJson(tasks.get(i)));
                if (i < tasks.size() - 1) sb.append(",");
                sb.append("\n");
            }
            sb.append("]");
            Files.writeString(Path.of(TASKS_FILE), sb.toString());
        } catch (Exception e) {
            System.out.println(RED + "Error saving tasks: " + e.getMessage() + RESET);
        }
    }

    static void saveActivity(List<String> log) {
        try {
            StringBuilder sb = new StringBuilder("[\n");
            for (int i = 0; i < log.size(); i++) {
                sb.append("  \"").append(log.get(i).replace("\"", "\\\"")).append("\"");
                if (i < log.size() - 1) sb.append(",");
                sb.append("\n");
            }
            sb.append("]");
            Files.writeString(Path.of(ACTIVITY_FILE), sb.toString());
        } catch (Exception e) {
            System.out.println(RED + "Error saving activity: " + e.getMessage() + RESET);
        }
    }

    // ── Hand-rolled JSON task parser ─────────────────────────────────────────
    static List<Task> parseTasks(String json) {
        List<Task> out = new ArrayList<>();
        // Split into task objects
        List<String> objects = splitJsonObjects(json);
        for (String obj : objects) {
            Task t = new Task();
            t.id          = extractStr(obj, "id");
            t.title       = extractStr(obj, "title");
            t.dueISO      = extractStr(obj, "dueISO");
            t.priority    = extractStr(obj, "priority");
            t.status      = extractStr(obj, "status");
            t.notes       = extractStr(obj, "notes");
            t.createdAt   = extractLong(obj, "createdAt");
            t.completedAt = extractLong(obj, "completedAt");
            if (t.id != null && !t.id.isEmpty()) out.add(t);
        }
        return out;
    }

    static String extractStr(String json, String key) {
        String pattern = "\"" + key + "\"";
        int idx = json.indexOf(pattern);
        if (idx == -1) return "";
        int colon = json.indexOf(':', idx + pattern.length());
        if (colon == -1) return "";
        int start = json.indexOf('"', colon + 1);
        if (start == -1) return "";
        int end = start + 1;
        while (end < json.length()) {
            if (json.charAt(end) == '"' && json.charAt(end - 1) != '\\') break;
            end++;
        }
        return json.substring(start + 1, end).replace("\\\"", "\"").replace("\\n", "\n");
    }

    static long extractLong(String json, String key) {
        String pattern = "\"" + key + "\"";
        int idx = json.indexOf(pattern);
        if (idx == -1) return 0;
        int colon = json.indexOf(':', idx + pattern.length());
        if (colon == -1) return 0;
        int start = colon + 1;
        while (start < json.length() && json.charAt(start) == ' ') start++;
        if (start < json.length() && json.charAt(start) == 'n') return 0; // null
        int end = start;
        while (end < json.length() && (Character.isDigit(json.charAt(end)) || json.charAt(end) == '-')) end++;
        try { return Long.parseLong(json.substring(start, end)); }
        catch (Exception e) { return 0; }
    }

    static List<String> splitJsonObjects(String json) {
        List<String> objects = new ArrayList<>();
        int depth = 0, start = -1;
        for (int i = 0; i < json.length(); i++) {
            char c = json.charAt(i);
            if (c == '{') { if (depth++ == 0) start = i; }
            else if (c == '}') { if (--depth == 0 && start != -1) objects.add(json.substring(start, i + 1)); }
        }
        return objects;
    }

    static List<String> splitJsonArray(String raw) {
        // Split comma-delimited quoted strings (not nested objects)
        List<String> out = new ArrayList<>();
        boolean inQuote = false;
        StringBuilder cur = new StringBuilder();
        for (int i = 0; i < raw.length(); i++) {
            char c = raw.charAt(i);
            if (c == '"' && (i == 0 || raw.charAt(i-1) != '\\')) inQuote = !inQuote;
            if (c == ',' && !inQuote) { out.add(cur.toString()); cur = new StringBuilder(); }
            else cur.append(c);
        }
        if (cur.length() > 0) out.add(cur.toString());
        return out;
    }

    static String taskToJson(Task t) {
        return String.format(
            "  {\"id\":\"%s\",\"title\":\"%s\",\"dueISO\":\"%s\"," +
            "\"priority\":\"%s\",\"status\":\"%s\",\"notes\":\"%s\"," +
            "\"createdAt\":%d,\"completedAt\":%s}",
            esc(t.id), esc(t.title), esc(t.dueISO),
            esc(t.priority), esc(t.status), esc(t.notes),
            t.createdAt, t.completedAt == 0 ? "null" : String.valueOf(t.completedAt)
        );
    }

    static String esc(String s) {
        return (s == null ? "" : s).replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n");
    }

    // ========================================================================
    //  SECTION 2 - Utility helpers
    // ========================================================================

    static String uid() {
        return System.currentTimeMillis() + "_" +
               Long.toHexString((long)(Math.random() * 0xFFFFFFL));
    }

    static String toDueISO(String date, String time) {
        try {
            LocalDateTime ldt = LocalDateTime.parse(date + "T" + time + ":00");
            return ldt.atOffset(ZoneOffset.UTC).format(DateTimeFormatter.ISO_OFFSET_DATE_TIME);
        } catch (Exception e) { return null; }
    }

    static String formatDateTime(String iso) {
        try {
            Instant inst = Instant.parse(iso);
            return DateTimeFormatter.ofPattern("MMM d, yyyy HH:mm")
                .withZone(ZoneId.systemDefault()).format(inst);
        } catch (Exception e) { return iso; }
    }

    static String relativeTime(long minutes) {
        if (minutes < 0)  return "OVERDUE by " + Math.abs(minutes) + " min";
        if (minutes < 60) return "due in " + minutes + " min";
        long h = minutes / 60, d = h / 24;
        return d > 0 ? "due in " + d + "d " + (h % 24) + "h" : "due in " + h + "h";
    }

    // ========================================================================
    //  SECTION 3 - DSA: Filtering + multi-key sorting  O(n log n)
    // ========================================================================

    static List<Task> filteredTasks(List<Task> all, String search,
                                    String status, String priority, String sortBy) {
        String q = search.toLowerCase();
        List<Task> out = all.stream().filter(t -> {
            if (!q.isEmpty() && !t.title.toLowerCase().contains(q)
                             && !t.notes.toLowerCase().contains(q)) return false;
            if (!status.equals("all")   && !t.status.equals(status))     return false;
            if (!priority.equals("all") && !t.priority.equals(priority)) return false;
            return true;
        }).collect(Collectors.toCollection(ArrayList::new));

        Comparator<Task> cmp;
        switch (sortBy) {
            case "created":  cmp = Comparator.comparingLong((Task t) -> t.createdAt).reversed(); break;
            case "priority": cmp = Comparator.comparingInt(t -> PRIORITY_RANK.getOrDefault(t.priority, 99)); break;
            default:         cmp = Comparator.comparing(t -> t.dueISO); break;
        }
        out.sort(cmp);
        return out;
    }

    // ========================================================================
    //  SECTION 4 - DSA: Counting + percentage metrics  O(n) single pass
    // ========================================================================

    static int[] statusMetrics(List<Task> tasks) {
        // [total, pending, inProgress, completed]
        int[] c = new int[4];
        c[0] = tasks.size();
        for (Task t : tasks) {
            if (t.status.equals("Pending"))     c[1]++;
            else if (t.status.equals("In Progress")) c[2]++;
            else if (t.status.equals("Completed"))   c[3]++;
        }
        return c;
    }

    // ========================================================================
    //  SECTION 5 - DSA: Deadline proximity sort  O(n log n)
    // ========================================================================

    static List<long[]> upcomingDeadlines(List<Task> tasks, long now, int limit) {
        // Returns list of [taskIndex, minutes] sorted by minutes
        List<long[]> pairs = new ArrayList<>();
        for (int i = 0; i < tasks.size(); i++) {
            Task t = tasks.get(i);
            if (t.status.equals("Completed")) continue;
            try {
                long ms = Instant.parse(t.dueISO).toEpochMilli();
                pairs.add(new long[]{ i, (ms - now) / 60000 });
            } catch (Exception ignored) {}
        }
        pairs.sort(Comparator.comparingLong(p -> p[1]));
        return pairs.subList(0, Math.min(limit, pairs.size()));
    }

    // ========================================================================
    //  SECTION 6 - DSA: Calendar frequency map  O(n)
    // ========================================================================

    static Map<Integer, Integer> taskCountByDay(List<Task> tasks, int year, int month) {
        Map<Integer, Integer> map = new TreeMap<>();
        for (Task t : tasks) {
            try {
                LocalDate d = Instant.parse(t.dueISO)
                    .atZone(ZoneId.systemDefault()).toLocalDate();
                if (d.getYear() == year && d.getMonthValue() == month) {
                    map.merge(d.getDayOfMonth(), 1, Integer::sum);
                }
            } catch (Exception ignored) {}
        }
        return map;
    }

    // ========================================================================
    //  SECTION 7 - DSA: Bounded activity log (queue with max-size cap)  O(1)
    // ========================================================================

    static List<String> addActivity(List<String> log, String message) {
        String entry = LocalDateTime.now()
            .format(DateTimeFormatter.ofPattern("M/d/yyyy, h:mm:ss a")) + " - " + message;
        log.add(entry);
        if (log.size() > MAX_ACTIVITY) return new ArrayList<>(log.subList(log.size() - MAX_ACTIVITY, log.size()));
        return log;
    }

    // ========================================================================
    //  SECTION 8 - DSA: Binary search (task lookup by createdAt)  O(log n)
    // ========================================================================

    static Task findTaskById(List<Task> tasks, String id) {
        return tasks.stream().filter(t -> t.id.equals(id)).findFirst().orElse(null);
    }

    // Binary search on a snapshot sorted by createdAt
    static Task binarySearchByCreatedAt(List<Task> sorted, long target) {
        int lo = 0, hi = sorted.size() - 1;
        while (lo <= hi) {
            int mid = (lo + hi) >>> 1;
            long v = sorted.get(mid).createdAt;
            if (v == target) return sorted.get(mid);
            if (v  <  target) lo = mid + 1;
            else              hi = mid - 1;
        }
        return null;
    }

    // ========================================================================
    //  SECTION 9 - Display helpers
    // ========================================================================

    static String priorityColor(String p) {
        return p.equals("High") ? RED : p.equals("Medium") ? YELLOW : GREEN;
    }

    static String statusColor(String s) {
        return s.equals("Completed") ? GREEN : s.equals("In Progress") ? CYAN : YELLOW;
    }

    static void printTask(Task t) {
        String pc = priorityColor(t.priority);
        String sc = statusColor(t.status);
        System.out.println("\n  " + BOLD + CYAN + "[" + t.id + "]" + RESET + " " + BOLD + t.title + RESET);
        System.out.println("  Due      : " + formatDateTime(t.dueISO));
        System.out.println("  Priority : " + pc + t.priority + RESET + "  Status: " + sc + t.status + RESET);
        if (t.notes != null && !t.notes.isEmpty())
            System.out.println("  Notes    : " + DIM + t.notes + RESET);
    }

    static void printMetrics(int[] m) {
        int total = m[0];
        System.out.println("\n" + BOLD + "  -- Task Metrics --" + RESET);
        System.out.println("  Total      : " + total);
        int pendingPct   = total > 0 ? Math.round(m[1] * 100f / total) : 0;
        int progressPct  = total > 0 ? Math.round(m[2] * 100f / total) : 0;
        int completedPct = total > 0 ? Math.round(m[3] * 100f / total) : 0;
        System.out.println("  " + YELLOW + "Pending    : " + m[1] + " (" + pendingPct  + "%)" + RESET);
        System.out.println("  " + CYAN   + "In Progress: " + m[2] + " (" + progressPct + "%)" + RESET);
        System.out.println("  " + GREEN  + "Completed  : " + m[3] + " (" + completedPct + "%)" + RESET);
    }

    static void printHelp() {
        System.out.println("\n" + BOLD + CYAN + "Commands:" + RESET);
        System.out.println("  help");
        System.out.println("  add");
        System.out.println("  list   [--search <text>] [--status Pending|\"In Progress\"|Completed|all]");
        System.out.println("         [--priority High|Medium|Low|all] [--sort deadline|created|priority]");
        System.out.println("  update <id>");
        System.out.println("  status <id> <Pending|\"In Progress\"|Completed>");
        System.out.println("  delete <id>");
        System.out.println("  clear-completed");
        System.out.println("  metrics");
        System.out.println("  upcoming [limit]");
        System.out.println("  calendar [year] [month 1-12]");
        System.out.println("  activity [limit]");
        System.out.println("  search   <text>");
        System.out.println("  export   [filepath]");
        System.out.println("  import   <filepath>");
        System.out.println("  exit");
        System.out.println();
    }

    // ========================================================================
    //  SECTION 10 - CLI argument parsing helpers
    // ========================================================================

    static List<String> splitCommand(String input) {
        List<String> out = new ArrayList<>();
        StringBuilder cur = new StringBuilder();
        boolean inQuote = false;
        for (char ch : input.toCharArray()) {
            if (ch == '"') { inQuote = !inQuote; continue; }
            if (ch == ' ' && !inQuote) { if (cur.length() > 0) { out.add(cur.toString()); cur = new StringBuilder(); } }
            else cur.append(ch);
        }
        if (cur.length() > 0) out.add(cur.toString());
        return out;
    }

    static Map<String, String> parseFlags(List<String> parts) {
        Map<String, String> flags = new LinkedHashMap<>();
        for (int i = 0; i < parts.size(); i++) {
            if (!parts.get(i).startsWith("--")) continue;
            String key  = parts.get(i).substring(2);
            String next = (i + 1 < parts.size()) ? parts.get(i + 1) : null;
            if (next == null || next.startsWith("--")) flags.put(key, "true");
            else { flags.put(key, next); i++; }
        }
        return flags;
    }

    // ========================================================================
    //  SECTION 11 - Main REPL loop
    // ========================================================================

    public static void main(String[] args) throws Exception {
        List<Task>   tasks    = loadTasks();
        List<String> activity = loadActivity();

        Scanner sc = new Scanner(System.in);

        System.out.println("\n" + BOLD + CYAN + "+======================================+");
        System.out.println("|   Personal Task Tracker - Terminal  |");
        System.out.println("+======================================+" + RESET);
        printHelp();

        while (true) {
            System.out.print("\n" + CYAN + "tracker> " + RESET);
            if (!sc.hasNextLine()) break;
            String line = sc.nextLine().trim();
            if (line.isEmpty()) continue;

            List<String> parts = splitCommand(line);
            String cmd = parts.get(0).toLowerCase();

            // -- exit --------------------------------------------------------
            if (cmd.equals("exit") || cmd.equals("quit")) {
                System.out.println("Bye!");
                break;
            }

            // -- help --------------------------------------------------------
            if (cmd.equals("help")) { printHelp(); continue; }

            // -- add ---------------------------------------------------------
            if (cmd.equals("add")) {
                System.out.print("Title: ");
                String title = sc.nextLine().trim();
                System.out.print("Date (YYYY-MM-DD): ");
                String date  = sc.nextLine().trim();
                System.out.print("Time (HH:MM 24h): ");
                String time  = sc.nextLine().trim();
                System.out.print("Priority (High/Medium/Low) [Medium]: ");
                String priorityIn = sc.nextLine().trim();
                System.out.print("Status (Pending/In Progress/Completed) [Pending]: ");
                String statusIn   = sc.nextLine().trim();
                System.out.print("Notes (optional): ");
                String notes = sc.nextLine().trim();

                String dueISO = toDueISO(date, time);
                if (title.isEmpty() || dueISO == null) {
                    System.out.println(RED + "Invalid title / date / time." + RESET); continue;
                }

                Task task = new Task(
                    uid(), title, dueISO,
                    PRIORITY_VALUES.contains(priorityIn) ? priorityIn : "Medium",
                    STATUS_VALUES.contains(statusIn)     ? statusIn   : "Pending",
                    notes, System.currentTimeMillis()
                );
                if (task.status.equals("Completed")) task.completedAt = System.currentTimeMillis();

                tasks.add(task);
                activity = addActivity(activity, "Created task: \"" + title + "\"");
                saveTasks(tasks); saveActivity(activity);
                System.out.println(GREEN + "Task added (id: " + task.id + ")" + RESET);
                continue;
            }

            // -- list --------------------------------------------------------
            if (cmd.equals("list")) {
                Map<String, String> flags = parseFlags(parts.subList(1, parts.size()));
                List<Task> list = filteredTasks(tasks,
                    flags.getOrDefault("search",   ""),
                    flags.getOrDefault("status",   "all"),
                    flags.getOrDefault("priority", "all"),
                    flags.getOrDefault("sort",     "deadline")
                );
                if (list.isEmpty()) { System.out.println("No tasks found."); continue; }
                list.forEach(TaskTracker::printTask);
                System.out.println("\n  " + DIM + "Total: " + list.size() + RESET);
                continue;
            }

            // -- search -------------------------------------------------------
            if (cmd.equals("search")) {
                String q = String.join(" ", parts.subList(1, parts.size()));
                List<Task> list = filteredTasks(tasks, q, "all", "all", "deadline");
                if (list.isEmpty()) { System.out.println("No matching tasks."); continue; }
                list.forEach(TaskTracker::printTask);
                continue;
            }

            // -- update -------------------------------------------------------
            if (cmd.equals("update")) {
                String id   = parts.size() > 1 ? parts.get(1) : "";
                Task   task = id.isEmpty() ? null : findTaskById(tasks, id);
                if (task == null) { System.out.println("Task not found."); continue; }

                String dateDefault = task.dueISO.substring(0, 10);
                String timeDefault = task.dueISO.substring(11, 16);

                System.out.print("Title [" + task.title + "]: ");
                String title    = sc.nextLine().trim();
                System.out.print("Date  [" + dateDefault + "]: ");
                String date     = sc.nextLine().trim();
                System.out.print("Time  [" + timeDefault + "]: ");
                String time     = sc.nextLine().trim();
                System.out.print("Priority [" + task.priority + "]: ");
                String priority = sc.nextLine().trim();
                System.out.print("Status   [" + task.status + "]: ");
                String status   = sc.nextLine().trim();
                System.out.print("Notes    [" + task.notes + "]: ");
                String notes    = sc.nextLine().trim();

                String dueISO = toDueISO(
                    date.isEmpty() ? dateDefault : date,
                    time.isEmpty() ? timeDefault : time
                );
                if (dueISO == null) { System.out.println(RED + "Invalid date/time." + RESET); continue; }

                if (!title.isEmpty())    task.title    = title;
                task.dueISO  = dueISO;
                if (PRIORITY_VALUES.contains(priority)) task.priority = priority;
                if (STATUS_VALUES.contains(status))     task.status   = status;
                if (!notes.isEmpty())    task.notes    = notes;
                task.completedAt = task.status.equals("Completed")
                    ? (task.completedAt != 0 ? task.completedAt : System.currentTimeMillis()) : 0;

                activity = addActivity(activity, "Updated task: \"" + task.title + "\"");
                saveTasks(tasks); saveActivity(activity);
                System.out.println(GREEN + "Task updated." + RESET);
                continue;
            }

            // -- status -------------------------------------------------------
            if (cmd.equals("status")) {
                if (parts.size() < 3) {
                    System.out.println("Usage: status <id> <Pending|\"In Progress\"|Completed>"); continue;
                }
                String id         = parts.get(1);
                String nextStatus = String.join(" ", parts.subList(2, parts.size()));
                if (!STATUS_VALUES.contains(nextStatus)) {
                    System.out.println("Usage: status <id> <Pending|\"In Progress\"|Completed>"); continue;
                }
                Task task = findTaskById(tasks, id);
                if (task == null) { System.out.println("Task not found."); continue; }

                task.status      = nextStatus;
                task.completedAt = nextStatus.equals("Completed")
                    ? (task.completedAt != 0 ? task.completedAt : System.currentTimeMillis()) : 0;
                activity = addActivity(activity, "Status -> \"" + nextStatus + "\": \"" + task.title + "\"");
                saveTasks(tasks); saveActivity(activity);
                System.out.println(GREEN + "Status updated to \"" + nextStatus + "\"." + RESET);
                continue;
            }

            // -- delete -------------------------------------------------------
            if (cmd.equals("delete")) {
                String id   = parts.size() > 1 ? parts.get(1) : "";
                Task   task = id.isEmpty() ? null : findTaskById(tasks, id);
                if (task == null) { System.out.println("Task not found."); continue; }

                tasks.removeIf(t -> t.id.equals(id));
                activity = addActivity(activity, "Deleted task: \"" + task.title + "\"");
                saveTasks(tasks); saveActivity(activity);
                System.out.println(RED + "Task deleted." + RESET);
                continue;
            }

            // -- clear-completed ----------------------------------------------
            if (cmd.equals("clear-completed")) {
                int before = tasks.size();
                tasks.removeIf(t -> t.status.equals("Completed"));
                int removed = before - tasks.size();
                activity = addActivity(activity, "Cleared " + removed + " completed task(s)");
                saveTasks(tasks); saveActivity(activity);
                System.out.println(GREEN + "Removed " + removed + " completed task(s)." + RESET);
                continue;
            }

            // -- metrics ------------------------------------------------------
            if (cmd.equals("metrics")) {
                printMetrics(statusMetrics(tasks)); continue;
            }

            // -- upcoming -----------------------------------------------------
            if (cmd.equals("upcoming")) {
                int limit = 8;
                try { if (parts.size() > 1) limit = Math.abs(Integer.parseInt(parts.get(1))); }
                catch (Exception ignored) {}

                List<long[]> list = upcomingDeadlines(tasks, System.currentTimeMillis(), limit);
                if (list.isEmpty()) { System.out.println("No upcoming active tasks."); continue; }
                System.out.println("\n" + BOLD + "  -- Upcoming Deadlines --" + RESET);
                for (long[] pair : list) {
                    Task t = tasks.get((int) pair[0]);
                    System.out.println("  " + priorityColor(t.priority) + "[" + t.priority + "]"
                        + RESET + " " + t.title + " - " + relativeTime(pair[1]));
                }
                continue;
            }

            // -- calendar -----------------------------------------------------
            if (cmd.equals("calendar")) {
                LocalDate now = LocalDate.now();
                int year  = now.getYear();
                int month = now.getMonthValue();
                try {
                    if (parts.size() > 1) year  = Integer.parseInt(parts.get(1));
                    if (parts.size() > 2) month = Integer.parseInt(parts.get(2));
                } catch (Exception ignored) {}

                if (month < 1 || month > 12) {
                    System.out.println("Usage: calendar [year] [month 1-12]"); continue;
                }

                Map<Integer, Integer> counts = taskCountByDay(tasks, year, month);
                String label = year + "-" + String.format("%02d", month);
                if (counts.isEmpty()) { System.out.println("No tasks in " + label + "."); continue; }

                System.out.println("\n" + BOLD + "  -- Calendar: " + label + " --" + RESET);
                for (Map.Entry<Integer, Integer> e : counts.entrySet()) {
                    String bar = "#".repeat(Math.min(e.getValue(), 20));
                    System.out.println("  Day " + String.format("%2d", e.getKey()) +
                        " : " + CYAN + bar + RESET + " " + e.getValue());
                }
                continue;
            }

            // -- activity -----------------------------------------------------
            if (cmd.equals("activity")) {
                int limit = 20;
                try { if (parts.size() > 1) limit = Math.abs(Integer.parseInt(parts.get(1))); }
                catch (Exception ignored) {}

                int from = Math.max(0, activity.size() - limit);
                List<String> slice = new ArrayList<>(activity.subList(from, activity.size()));
                Collections.reverse(slice);
                if (slice.isEmpty()) { System.out.println("No activity yet."); continue; }
                System.out.println("\n" + BOLD + "  -- Activity Log (last " + slice.size() + ") --" + RESET);
                slice.forEach(e -> System.out.println("  " + DIM + e + RESET));
                continue;
            }

            // -- export -------------------------------------------------------
            if (cmd.equals("export")) {
                String target = parts.size() > 1 ? parts.get(1) : "tracker_export.json";
                try {
                    StringBuilder sb = new StringBuilder();
                    sb.append("{\"exportedAt\":\"").append(Instant.now()).append("\",\"tasks\":[\n");
                    for (int i = 0; i < tasks.size(); i++) {
                        sb.append(taskToJson(tasks.get(i)));
                        if (i < tasks.size() - 1) sb.append(",");
                        sb.append("\n");
                    }
                    sb.append("]}");
                    Files.writeString(Path.of(target), sb.toString());
                    activity = addActivity(activity, "Exported to " + target);
                    saveTasks(tasks); saveActivity(activity);
                    System.out.println(GREEN + "Exported to: " + target + RESET);
                } catch (Exception e) {
                    System.out.println(RED + "Export failed: " + e.getMessage() + RESET);
                }
                continue;
            }

            // -- import -------------------------------------------------------
            if (cmd.equals("import")) {
                if (parts.size() < 2) { System.out.println("Usage: import <filepath>"); continue; }
                try {
                    String raw = Files.readString(Path.of(parts.get(1)));
                    List<Task> imported = parseTasks(raw);
                    if (imported.isEmpty()) {
                        System.out.println(RED + "Invalid import file or no tasks found." + RESET); continue;
                    }
                    tasks = imported;
                    activity = addActivity(activity, "Imported " + tasks.size() + " task(s) from " + parts.get(1));
                    saveTasks(tasks); saveActivity(activity);
                    System.out.println(GREEN + "Imported " + tasks.size() + " task(s)." + RESET);
                } catch (Exception e) {
                    System.out.println(RED + "Import failed: " + e.getMessage() + RESET);
                }
                continue;
            }

            System.out.println("Unknown command. Type " + CYAN + "help" + RESET + " for the list.");
        }

        sc.close();
    }
}
