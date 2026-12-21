// Live updates from the game, and start-up.
// The files in js/ are plain scripts loaded in order by index.html and share their top-level names.
"use strict";

function initSSE() {
    try {
        const sse = new EventSource("/api/events");

        sse.onopen = () => setConnection("live", "Live");
        sse.addEventListener("connected", () => setConnection("live", "Live"));

        sse.addEventListener("board_updated", (evt) => {
            try {
                const data = evt.data ? JSON.parse(evt.data) : null;
                const updatedId = data ? data.pageId : null;
                if (liveFollow || (updatedId && updatedId === currentPageId)) {
                    fetchBoardData(liveFollow ? "" : currentPageId);
                }
            } catch (e) {
                fetchBoardData();
            }
            fetchPagesList();
            if (tasksShown) fetchTasks();
        });

        sse.addEventListener("tasks_updated", () => { if (tasksShown) fetchTasks(); });

        sse.onerror = () => setConnection("connecting", "Reconnecting");
    } catch (e) {
        console.warn("SSE unsupported or failed, polling fallback", e);
        setInterval(() => {
            fetchBoardData();
            fetchPagesList();
        }, 5000);
    }
}

function setConnection(state, text) {
    connectionBadge.className = "conn conn-" + state;
    connectionText.textContent = text;
}

// Initialize
updateUnitModeUI();
resizeCanvas();
fetchPagesList();
loadEditKey();
fetchBoardData().then(() => {
    fitView();
});
initSSE();
