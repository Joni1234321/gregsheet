// The Task board tab, like GTNH Planner's: Blocked, To do, Doing and Done columns of build jobs, and a task's page over them.
// The game keeps the tasks and their rules (CoreTasks): every change goes to it, and the new list comes back.
// The files in js/ are plain scripts loaded in order by index.html and share their top-level names.
"use strict";

const taskBoardTab = document.getElementById("taskBoardTab");
const taskBoard = document.getElementById("taskBoard");
/** The game's columns: status, name and dot colour. */
const TASK_COLUMNS = [["BLOCKED", "Blocked", C.problem], ["TODO", "To do", C.muted], ["DOING", "Doing", C.input], ["DONE", "Done", C.power]];
/** Priority, name, mark (more bars, more urgent) and colour. */
const PRIORITIES = [["LOW", "Low", "—", C.muted], ["MEDIUM", "Medium", "=", "#e6d05a"], ["HIGH", "High", "≡", C.problem]];

let tasks = [];
let tasksShown = false;
/** The task whose page is open, or null. */
let openTaskId = null;
/** Its title is being typed. */
let renamingTask = false;
let draggedTaskId = null;

async function fetchTasks() {
    try {
        const resp = await fetch("/api/tasks", { cache: "no-store" });
        if (!resp.ok) throw new Error("HTTP " + resp.status);
        tasks = (await resp.json()).tasks || [];
        renderTasks();
    } catch (e) {
        console.warn("Failed to fetch tasks:", e);
    }
}

/** Sends one Task board change. Returns the changed task's id (a new task's, to open it), or null when the game refused. */
async function sendTaskEdit(edit) {
    const answer = await postEdit(edit);
    if (!answer) {
        fetchTasks();
        return null;
    }
    tasks = answer.tasks.tasks || [];
    renderTasks();
    return answer.id;
}

function findTask(id) {
    return tasks.find(t => t.id === id);
}

function columnOf(status) {
    return TASK_COLUMNS.find(c => c[0] === status) || TASK_COLUMNS[1];
}

function tickedCount(t) {
    return t.things.filter(th => th.ticked).length;
}

/** "52m ago". */
function ago(since) {
    const min = Math.floor((Date.now() - since) / 60000);
    return min < 1 ? "just now" : min < 60 ? min + "m ago" : min < 1440 ? Math.floor(min / 60) + "h ago" : Math.floor(min / 1440) + "d ago";
}

/** Switches the main area between the board and the Task board. */
function setTasksShown(shown) {
    tasksShown = shown;
    document.body.classList.toggle("tasks-view", shown);
    taskBoard.classList.toggle("hidden", !shown);
    taskBoardTab.classList.toggle("active", shown);
    pageTitleBadge.classList.toggle("active", !shown);
    localStorage.setItem("gtcalcboard_view", shown ? "tasks" : "board");
    hideTooltip();
    closeRecipeSearch();
    if (shown) fetchTasks();
    else resizeCanvas();
}

/** The columns, and the open task's page over them. A page with a text box in use is left as it is until the box is left. */
function renderTasks() {
    if (openTaskId && !findTask(openTaskId)) openTaskId = null;
    const columns = el("div", "tk-columns");
    for (const [status, name, color] of TASK_COLUMNS) columns.append(taskColumn(status, name, color));
    const page = taskBoard.querySelector(".tk-shade");
    if (page && openTaskId && page.contains(document.activeElement) && /^(INPUT|TEXTAREA)$/.test(document.activeElement.tagName) && document.activeElement.type !== "checkbox") {
        taskBoard.firstChild.replaceWith(columns);
        return;
    }
    taskBoard.replaceChildren(columns);
    if (openTaskId) taskBoard.append(taskPage(findTask(openTaskId)));
    const title = taskBoard.querySelector(".tk-title-input");
    if (title) {
        title.focus();
        title.select();
    }
}

function taskColumn(status, name, color) {
    const list = tasks.filter(t => t.status === status);
    const col = el("div", "tk-col");
    const head = el("div", "tk-col-head");
    const dot = el("span", "tk-dot", "●");
    dot.style.color = color;
    const add = el("button", "tk-add", "+");
    add.title = "New task in " + name;
    add.addEventListener("click", async () => {
        const id = await sendTaskEdit({ task: "create", status, title: "New task" });
        if (id) openTask(id, true);
    });
    head.append(dot, el("span", "tk-col-name", name), el("span", "tk-count", String(list.length)), add);
    const cards = el("div", "tk-cards");
    for (const t of list) cards.append(taskCard(t));
    col.append(head, cards);
    col.addEventListener("dragover", e => {
        if (!draggedTaskId) return;
        e.preventDefault();
        col.classList.toggle("drop", findTask(draggedTaskId)?.status !== status);
    });
    col.addEventListener("dragleave", e => { if (!col.contains(e.relatedTarget)) col.classList.remove("drop"); });
    col.addEventListener("drop", e => {
        e.preventDefault();
        col.classList.remove("drop");
        const t = findTask(draggedTaskId);
        draggedTaskId = null;
        if (t && t.status !== status) sendTaskEdit({ task: "status", id: t.id, status });
    });
    return col;
}

/** Title and priority mark on top; below, "waiting" while it waits on an unfinished task, and the ticked things. */
function taskCard(t) {
    const card = el("div", "tk-card");
    card.draggable = true;
    const p = PRIORITIES.find(x => x[0] === t.priority) || PRIORITIES[1];
    const mark = el("span", "tk-prio", p[2]);
    mark.style.color = p[3];
    mark.title = p[1] + " priority";
    const top = el("div", "tk-card-top");
    top.append(el("span", "tk-card-title", stripFormatting(t.title)), mark);
    const foot = el("div", "tk-card-foot");
    foot.append(el("span", "tk-waiting", t.waiting ? "waiting" : ""));
    if (t.things.length > 0) foot.append(el("span", "tk-ticked" + (tickedCount(t) === t.things.length ? " all" : ""), "✓ " + tickedCount(t) + "/" + t.things.length));
    card.append(top, foot);
    card.addEventListener("click", () => openTask(t.id, false));
    card.addEventListener("dragstart", e => {
        draggedTaskId = t.id;
        e.dataTransfer.effectAllowed = "move";
        e.dataTransfer.setData("text/plain", t.id);
        card.classList.add("dragging");
    });
    card.addEventListener("dragend", () => {
        draggedTaskId = null;
        card.classList.remove("dragging");
    });
    return card;
}

function openTask(id, rename) {
    openTaskId = id;
    renamingTask = rename;
    renderTasks();
}

function closeTask() {
    openTaskId = null;
    renamingTask = false;
    renderTasks();
}

/** The task page: breadcrumb and ×, then title, notes and things on the left; status, priority, links, facts and Delete on the right. */
function taskPage(t) {
    const shade = el("div", "tk-shade");
    shade.addEventListener("mousedown", e => { if (e.target === shade) closeTask(); });
    const head = el("div", "tk-page-head");
    const back = el("span", "tk-crumb-link", "Task board");
    back.addEventListener("click", closeTask);
    const close = el("button", "tk-close", "×");
    close.title = "Back to the Task board (Esc)";
    close.addEventListener("click", closeTask);
    head.append(back, el("span", "tk-crumb-sep", "/"), el("span", "tk-crumb", columnOf(t.status)[1]), close);
    const main = el("div", "tk-main");
    main.append(renamingTask ? titleInput(t) : titleText(t), el("div", "tk-label", "Notes"));
    const notes = el("textarea", "tk-notes");
    notes.value = t.notes;
    notes.placeholder = "Add notes";
    notes.maxLength = 2000;
    notes.addEventListener("blur", () => { if (notes.value !== t.notes) sendTaskEdit({ task: "notes", id: t.id, notes: notes.value }); });
    const ticked = tickedCount(t);
    const bar = el("div", "tk-bar");
    const fill = el("div", "tk-bar-fill");
    fill.style.width = (t.things.length ? 100 * ticked / t.things.length : 0) + "%";
    bar.append(fill);
    const list = el("div", "tk-things");
    t.things.forEach((th, i) => list.append(thingRow(t, th, i)));
    if (t.things.length === 0) list.append(el("div", "tk-none", "No machines yet."));
    main.append(notes, el("div", "tk-label", "Things " + ticked + "/" + t.things.length), bar, list, el("div", "tk-hint", "Add machines in the game: Add to Tasks on a machine's right-click menu."));
    const body = el("div", "tk-page-body");
    body.append(main, taskSide(t));
    const page = el("div", "tk-page");
    page.append(head, body);
    shade.append(page);
    return shade;
}

function titleText(t) {
    const title = el("h2", "tk-title", stripFormatting(t.title));
    title.title = "Click to rename";
    title.addEventListener("click", () => {
        renamingTask = true;
        renderTasks();
    });
    return title;
}

/** Enter or leaving the box keeps the typed title (an empty one keeps the old), Esc drops it. */
function titleInput(t) {
    const input = el("input", "tk-title-input");
    input.type = "text";
    input.value = t.title;
    input.maxLength = 80;
    let done = false;
    const finish = keep => {
        if (done) return;
        done = true;
        renamingTask = false;
        input.blur();
        if (keep && input.value.trim() && input.value.trim() !== t.title) sendTaskEdit({ task: "rename", id: t.id, title: input.value });
        else renderTasks();
    };
    input.addEventListener("keydown", e => {
        if (e.key === "Enter") finish(true);
        else if (e.key === "Escape") {
            e.stopPropagation();
            finish(false);
        }
    });
    input.addEventListener("blur", () => finish(true));
    return input;
}

/** A tick box, the machine with its count from its page's Overview, the page (or why it is gone), and Show. */
function thingRow(t, th, index) {
    const row = el("div", "tk-thing" + (th.gone ? " gone" : th.ticked ? " ticked" : ""));
    const box = el("input");
    box.type = "checkbox";
    box.checked = th.ticked;
    box.addEventListener("change", () => sendTaskEdit({ task: "tick", id: t.id, thing: index }));
    const icon = iconImg("ITEM", th.icon);
    icon.className = "tk-icon";
    const text = el("div", "tk-thing-text");
    text.append(el("div", "tk-thing-name", (th.count != null ? th.count + "× " : "") + stripFormatting(th.machine)), el("div", "tk-thing-where", th.gone ? (th.gone === "PAGE" ? "page gone" : "machines gone") : "On " + th.pageName));
    const show = el("button", "tb", "Show");
    show.disabled = !!th.gone;
    show.title = "Open its page with these machines selected";
    show.addEventListener("click", () => showThing(th));
    row.append(box, icon, text, show);
    return row;
}

/** Switches to the thing's page on the board tab, with its machines selected and in the middle. */
function showThing(th) {
    setTasksShown(false);
    setLiveFollow(false);
    currentPageId = th.pageId;
    fetchBoardData(th.pageId).then(() => focusNodes((boardData.nodes || []).filter(n => th.nodeIds.includes(n.id))));
}

function taskSide(t) {
    const side = el("div", "tk-side");
    side.append(el("div", "tk-side-label", "STATUS"), choice(TASK_COLUMNS.map(c => [c[0], c[1]]), t.status, "●", columnOf(t.status)[2], v => sendTaskEdit({ task: "status", id: t.id, status: v })));
    const p = PRIORITIES.find(x => x[0] === t.priority) || PRIORITIES[1];
    side.append(el("div", "tk-side-label", "PRIORITY"), choice(PRIORITIES.map(x => [x[0], x[1]]), t.priority, p[2], p[3], v => sendTaskEdit({ task: "priority", id: t.id, priority: v })));
    side.append(el("div", "tk-side-label", "WAITING ON"));
    for (const id of t.waitingOn) {
        const o = findTask(id);
        if (o) side.append(taskLink(o, () => sendTaskEdit({ task: "unwait", id: t.id, other: id })));
    }
    const add = el("select", "tk-add-wait");
    add.append(new Option("+ Add", ""));
    for (const id of t.candidates) add.append(new Option(stripFormatting(findTask(id).title), id));
    add.disabled = t.candidates.length === 0;
    add.title = add.disabled ? "No other task it could wait on" : "Wait on another task first";
    add.addEventListener("change", () => { if (add.value) sendTaskEdit({ task: "wait", id: t.id, other: add.value }); });
    side.append(add, el("div", "tk-side-label", "UNBLOCKS"));
    const unblocks = tasks.filter(o => o.waitingOn.includes(t.id));
    if (unblocks.length === 0) side.append(el("div", "tk-none", "Nothing waits on it."));
    for (const o of unblocks) side.append(taskLink(o, null));
    const days = Math.floor((Date.now() - t.statusSince) / 86400000);
    const column = columnOf(t.status)[1];
    side.append(el("div", "tk-rule"), fact("Made", ago(t.made)), fact("Time", days < 1 ? "In " + column + " under a day" : "In " + column + " for " + days + " d"));
    const del = el("button", "tb tk-delete", "Delete task");
    del.addEventListener("click", () => { if (confirm("Delete '" + stripFormatting(t.title) + "'? This can't be undone.")) sendTaskEdit({ task: "delete", id: t.id }); });
    side.append(del);
    return side;
}

/** A dropdown of [value, name] with a coloured mark in front. */
function choice(options, value, mark, color, onChange) {
    const wrap = el("div", "tk-choice");
    const dot = el("span", "tk-choice-mark", mark);
    dot.style.color = color;
    const select = el("select");
    for (const [v, name] of options) select.append(new Option(name, v));
    select.value = value;
    select.addEventListener("change", () => onChange(select.value));
    wrap.append(dot, select);
    return wrap;
}

/** Another task: its column's dot and title, a click opens it, and × runs remove when there is one. */
function taskLink(o, remove) {
    const row = el("div", "tk-link");
    const dot = el("span", "tk-dot", "●");
    dot.style.color = columnOf(o.status)[2];
    const name = el("span", "tk-link-name", stripFormatting(o.title));
    name.addEventListener("click", () => openTask(o.id, false));
    row.append(dot, name);
    if (remove) {
        const x = el("button", "tk-unlink", "×");
        x.title = "Stop waiting on it";
        x.addEventListener("click", remove);
        row.append(x);
    }
    return row;
}

function fact(name, value) {
    const row = el("div", "tk-fact");
    row.append(el("span", "tk-fact-name", name), el("span", "tk-fact-value", value));
    return row;
}

taskBoardTab.addEventListener("click", () => setTasksShown(true));
// On the Task board the page tab goes back to the board instead of opening the page list.
pageTitleBadge.addEventListener("click", e => {
    if (!tasksShown) return;
    e.stopImmediatePropagation();
    setTasksShown(false);
}, true);
// Esc leaves the notes, then closes the task page.
window.addEventListener("keydown", e => {
    if (!tasksShown || e.key !== "Escape") return;
    if (e.target.tagName === "TEXTAREA") e.target.blur();
    else if (openTaskId) closeTask();
});
if (localStorage.getItem("gtcalcboard_view") === "tasks") setTasksShown(true);
