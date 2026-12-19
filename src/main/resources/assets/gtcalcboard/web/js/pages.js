// Loading boards and the page list.
// The files in js/ are plain scripts loaded in order by index.html and share their top-level names.
"use strict";

async function fetchBoardData(pageId) {
    try {
        const targetId = pageId || (liveFollow ? "" : currentPageId);
        const params = new URLSearchParams();
        if (targetId) params.set("pageId", targetId);
        else params.set("live", "true");
        const resp = await fetch("/api/board?" + params.toString(), { cache: "no-store" });
        if (!resp.ok) throw new Error("HTTP " + resp.status);
        applyBoard(await resp.json());
    } catch (err) {
        console.warn("Failed to fetch board data:", err);
    }
}

/** Shows a board from the game. While a machine or wire is being dragged, it waits until the drag ends. */
function applyBoard(data) {
    if (editDrag) {
        pendingBoard = data;
        return;
    }
    pendingBoard = null;
    boardData = data;
    if (boardData.pageId) currentPageId = boardData.pageId;
    pruneSelection();
    updateBoardUI();
    requestRender();
}

function updateBoardUI() {
    const titleText = boardData.pageTitle || "Untitled Page";
    if (pageTitleText) {
        pageTitleText.textContent = titleText;
    } else if (pageTitleBadge) {
        pageTitleBadge.textContent = titleText;
    }

    const nodes = boardData.nodes || [];
    const conns = boardData.connections || [];
    nodeCountElem.textContent = nodes.length + " Nodes";
    wireCountElem.textContent = conns.length + " Wires";

    let totalPower = 0;
    for (const n of nodes) {
        if (n.metrics && typeof n.metrics.eut === "number") {
            totalPower += n.metrics.eut;
        }
    }
    powerBalanceElem.textContent = formatPower(totalPower);
    lastUpdatedElem.textContent = "Last sync: " + new Date().toLocaleTimeString();
}

async function fetchPagesList() {
    try {
        const resp = await fetch("/api/pages", { cache: "no-store" });
        if (!resp.ok) return;
        const data = await resp.json();
        availablePages = data.pages || [];
        renderPageList(pageSearchInput ? pageSearchInput.value : "");
    } catch (e) {
        console.warn("Failed to fetch pages:", e);
    }
}

function renderPageList(filterText) {
    if (!pageListContainer) return;
    pageListContainer.innerHTML = "";

    const query = (filterText || "").trim().toLowerCase();
    const filtered = availablePages.filter(p => !query || (p.title && p.title.toLowerCase().includes(query)) || (p.folder && p.folder.toLowerCase().includes(query)));

    if (filtered.length === 0) {
        const empty = document.createElement("div");
        empty.style.cssText = "padding:12px; text-align:center; color:var(--text-muted); font-size:11px;";
        empty.textContent = "No pages found";
        pageListContainer.appendChild(empty);
        return;
    }

    const folderMap = new Map();
    for (const p of filtered) {
        const folder = p.folder || "";
        if (!folderMap.has(folder)) {
            folderMap.set(folder, []);
        }
        folderMap.get(folder).push(p);
    }

    for (const [folder, pages] of folderMap) {
        if (folder) {
            const groupTitle = document.createElement("div");
            groupTitle.className = "page-list-group-title";
            groupTitle.textContent = "📁 " + folder;
            pageListContainer.appendChild(groupTitle);
        }

        for (const p of pages) {
            const item = document.createElement("div");
            item.className = "page-item" + (p.id === currentPageId ? " active" : "");

            const info = document.createElement("div");
            info.className = "page-item-info";

            const icon = document.createElement("span");
            icon.className = "page-item-icon";
            icon.textContent = p.isModule ? "🧩" : (p.isPinned ? "📌" : "📄");

            const title = document.createElement("span");
            title.className = "page-item-title";
            title.textContent = p.title || "Untitled";

            info.appendChild(icon);
            info.appendChild(title);

            const badges = document.createElement("div");
            badges.className = "page-item-badges";

            if (p.isActive) {
                const activeTag = document.createElement("span");
                activeTag.className = "page-item-active-tag";
                activeTag.textContent = "● IN-GAME";
                badges.appendChild(activeTag);
            }

            const countBadge = document.createElement("span");
            countBadge.className = "page-item-node-count";
            countBadge.textContent = (p.nodeCount || 0) + " nodes";
            badges.appendChild(countBadge);

            item.appendChild(info);
            item.appendChild(badges);

            item.addEventListener("click", () => {
                selectPage(p.id, true);
            });

            pageListContainer.appendChild(item);
        }
    }
}

function selectPage(pageId, isManual) {
    currentPageId = pageId;
    if (isManual) {
        setLiveFollow(false);
    }
    fetchBoardData(pageId).then(() => {
        fitView();
    });
    closePageBrowser();
}

function setLiveFollow(enabled) {
    liveFollow = enabled;
    if (chkLiveFollow) {
        chkLiveFollow.checked = enabled;
    }
}

function togglePageBrowser() {
    if (!pageBrowserMenu) return;
    const isOpen = !pageBrowserMenu.classList.contains("hidden");
    if (isOpen) {
        closePageBrowser();
    } else {
        openPageBrowser();
    }
}

function openPageBrowser() {
    if (!pageBrowserMenu) return;
    pageBrowserMenu.classList.remove("hidden");
    if (pageSelectorWrapper) {
        pageSelectorWrapper.classList.add("open");
    }
    fetchPagesList();
    if (pageSearchInput) {
        pageSearchInput.value = "";
        pageSearchInput.focus();
    }
}

function closePageBrowser() {
    if (pageBrowserMenu) {
        pageBrowserMenu.classList.add("hidden");
    }
    if (pageSelectorWrapper) {
        pageSelectorWrapper.classList.remove("open");
    }
}

if (pageTitleBadge) {
    pageTitleBadge.addEventListener("click", (e) => {
        e.stopPropagation();
        togglePageBrowser();
    });
}

if (pageBrowserMenu) {
    pageBrowserMenu.addEventListener("click", (e) => {
        e.stopPropagation();
    });
}

if (pageSearchInput) {
    pageSearchInput.addEventListener("input", (e) => {
        renderPageList(e.target.value);
    });
}

if (chkLiveFollow) {
    chkLiveFollow.addEventListener("change", (e) => {
        setLiveFollow(e.target.checked);
        if (liveFollow) {
            fetchBoardData("").then(() => fitView());
        }
    });
}

document.addEventListener("click", (e) => {
    if (pageSelectorWrapper && !pageSelectorWrapper.contains(e.target)) {
        closePageBrowser();
    }
});
