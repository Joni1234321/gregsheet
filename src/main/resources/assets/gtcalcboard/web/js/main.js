// Live updates from the game, and start-up.
// The files in js/ are plain scripts loaded in order by index.html and share their top-level names.
"use strict";

function initSSE() {
    try {
        const sse = new EventSource("/api/events");

        sse.onopen = () => {
            connectionBadge.className = "badge badge-live";
            connectionText.textContent = "Live";
        };

        sse.addEventListener("connected", () => {
            connectionBadge.className = "badge badge-live";
            connectionText.textContent = "Live";
        });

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
        });

        sse.onerror = () => {
            connectionBadge.className = "badge badge-connecting";
            connectionText.textContent = "Reconnecting...";
        };
    } catch (e) {
        console.warn("SSE unsupported or failed, polling fallback", e);
        setInterval(() => {
            fetchBoardData();
            fetchPagesList();
        }, 5000);
    }
}

// Initialize
resizeCanvas();
fetchPagesList();
loadEditKey();
fetchBoardData().then(() => {
    fitView();
});
initSSE();
