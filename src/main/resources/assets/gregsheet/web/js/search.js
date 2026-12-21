// Adding machines: a recipe search that asks the game, and adds the pick where the search was opened.
// Opened from Add Recipe, a double-click or A on empty board, or by dropping a wire on empty board,
// in which case the recipes that make or use that slot's item come first and the pick comes in wired.
// The files in js/ are plain scripts loaded in order by index.html and share their top-level names.
"use strict";

const recipeSearch = document.getElementById("recipeSearch");
const recipeSearchInput = document.getElementById("recipeSearchInput");
const recipeSearchHint = document.getElementById("recipeSearchHint");
const recipeSearchList = document.getElementById("recipeSearchList");

/** Where the pick goes: { x, y, wire: { node, port, side } or null }, or null when closed. */
let recipeTarget = null;
let recipeResults = [];
let recipeIndex = 0;
let recipeTimer = null;
let recipeSeq = 0;

/** at: a board point, or null for the middle of the view. wire: the slot { node, index, isInput } the wire came from. */
function openRecipeSearch(at, wire) {
    if (!editingOn || !currentPageId) return;
    const point = at || screenToCanvas(canvas.clientWidth / 2, canvas.clientHeight / 2);
    recipeTarget = {
        x: point.x,
        y: point.y,
        wire: wire ? { node: wire.node.id, port: wire.index, side: wire.isInput ? "in" : "out" } : null
    };
    let hint = "";
    if (wire) {
        const stack = findPort(wire.node, wire.index, wire.isInput) || {};
        const name = stripFormatting(stack.displayName || stack.id || "this");
        hint = (wire.isInput ? "Recipes that make " : "Recipes that use ") + name;
    }
    recipeSearchHint.textContent = hint;
    recipeSearchHint.classList.toggle("hidden", !hint);
    recipeSearchInput.value = "";
    recipeResults = [];
    recipeSearchList.innerHTML = "";
    recipeSearch.classList.remove("hidden");
    hideTooltip();
    recipeSearchInput.focus();
    runRecipeSearch();
}

function closeRecipeSearch() {
    recipeTarget = null;
    recipeSeq++;
    clearTimeout(recipeTimer);
    recipeSearch.classList.add("hidden");
    recipeSearchInput.blur();
}

async function runRecipeSearch() {
    const seq = ++recipeSeq;
    const params = new URLSearchParams({ q: recipeSearchInput.value.trim() });
    if (recipeTarget && recipeTarget.wire) {
        params.set("page", currentPageId);
        params.set("node", recipeTarget.wire.node);
        params.set("port", recipeTarget.wire.port);
        params.set("side", recipeTarget.wire.side);
    }
    let answer;
    try {
        const resp = await fetch("/api/recipes?" + params, { cache: "no-store" });
        answer = await resp.json();
    } catch (e) {
        answer = null;
    }
    if (seq !== recipeSeq) return;
    recipeResults = answer ? answer.recipes || [] : [];
    recipeIndex = 0;
    let empty = "";
    if (!answer) empty = "The game is not reachable. Is Minecraft running?";
    else if (answer.loading) empty = "The game is still reading its recipes. Try again in a moment.";
    else if (recipeResults.length === 0) empty = "No recipes found.";
    renderRecipeResults(empty);
}

function recipeIcon(s) {
    const src = (s.type === "FLUID" ? "/api/icon/fluid?id=" : "/api/icon/item?id=") + encodeURIComponent(s.id);
    return `<img src="${src}" alt="" title="${escapeHtml(s.id)}">`;
}

function renderRecipeResults(empty) {
    if (empty) {
        recipeSearchList.innerHTML = `<div class="rs-empty">${escapeHtml(empty)}</div>`;
        return;
    }
    recipeSearchList.innerHTML = recipeResults.map((r, i) => `
        <div class="rs-row${i === recipeIndex ? " active" : ""}" data-index="${i}">
            <div class="rs-name">${escapeHtml(stripFormatting(r.name))}${r.supported ? "" : ` <span class="rs-warn">Generic</span>`}</div>
            <div class="rs-io">
                <span class="rs-machine">${escapeHtml(stripFormatting(r.machine))}</span>
                <span class="rs-icons">${r.inputs.map(recipeIcon).join("")}</span>
                <span class="rs-arrow">→</span>
                <span class="rs-icons">${r.outputs.map(recipeIcon).join("")}</span>
            </div>
        </div>`).join("");
}

function moveRecipeIndex(step) {
    if (recipeResults.length === 0) return;
    recipeIndex = (recipeIndex + step + recipeResults.length) % recipeResults.length;
    renderRecipeResults("");
    const row = recipeSearchList.querySelector(".rs-row.active");
    if (row) row.scrollIntoView({ block: "nearest" });
}

/** Adds the recipe. A card wired from an output goes to the right of the drop point, from an input to the left. */
function pickRecipe(r) {
    const target = recipeTarget;
    closeRecipeSearch();
    if (!target || !r) return;
    const wire = target.wire, cardWidth = boardData.cardWidth || 300;
    const x = wire ? (wire.side === "in" ? target.x - cardWidth - 20 : target.x + 20) : target.x - cardWidth / 2;
    const edit = { action: "add", recipe: r.id, x: Math.round(x), y: Math.round(target.y - 30) };
    if (wire) Object.assign(edit, wire);
    pendingBoard = null;
    sendEdit(edit);
}

recipeSearchInput.addEventListener("input", () => {
    clearTimeout(recipeTimer);
    recipeTimer = setTimeout(runRecipeSearch, 200);
});

recipeSearchInput.addEventListener("keydown", (e) => {
    if (e.key === "Escape") {
        closeRecipeSearch();
    } else if (e.key === "ArrowDown") {
        moveRecipeIndex(1);
    } else if (e.key === "ArrowUp") {
        moveRecipeIndex(-1);
    } else if (e.key === "Enter") {
        pickRecipe(recipeResults[recipeIndex]);
    } else {
        return;
    }
    e.preventDefault();
});

recipeSearchList.addEventListener("click", (e) => {
    const row = e.target.closest(".rs-row");
    if (row) pickRecipe(recipeResults[Number(row.dataset.index)]);
});

// Clicking anywhere outside the search closes it.
window.addEventListener("mousedown", (e) => {
    if (recipeTarget && !recipeSearch.contains(e.target)) closeRecipeSearch();
}, true);

document.getElementById("btnAddRecipe").addEventListener("click", (e) => {
    e.stopPropagation();
    openRecipeSearch(null, null);
});
