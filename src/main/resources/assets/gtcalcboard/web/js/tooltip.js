// What shows when hovering machines and boxes.
// The files in js/ are plain scripts loaded in order by index.html and share their top-level names.
"use strict";

function checkHover(sx, sy) {
    const pt = screenToCanvas(sx, sy);
    let found = null;

    if (boardData.nodes) {
        for (const n of boardData.nodes) {
            if (n.linkedSource) {
                const bBounds = getLinkedBadgeBounds(n);
                if (bBounds && pt.x >= bBounds.x && pt.x <= bBounds.x + bBounds.w && pt.y >= bBounds.y && pt.y <= bBounds.y + bBounds.h) {
                    found = { type: "linked_badge", node: n, bounds: bBounds };
                    break;
                }
            }
        }
        if (!found) {
            for (const n of boardData.nodes) {
                if (n.isFoldedInFrame) continue;
                const dims = resolveNodeDimensions(n);
                if (pt.x >= n.posX && pt.x <= n.posX + dims.w && pt.y >= n.posY && pt.y <= n.posY + dims.h) {
                    found = { type: "node", node: n };
                    break;
                }
            }
        }
        if (!found && boardData.frames) {
            for (const f of boardData.frames) {
                if (f.isSharedMachine && pt.x >= f.posX && pt.x <= f.posX + f.width && pt.y >= f.posY && pt.y <= f.posY + f.height) {
                    if (f.viewMode === "EMBEDDED_PANEL" && pt.y > f.posY + 44) continue;
                    found = { type: "frame", frame: f };
                    break;
                }
            }
        }
    }

    if (found !== hoveredObject) {
        hoveredObject = found;
        requestRender();
        updateTooltip(sx, sy);
    } else if (found) {
        positionTooltip(sx, sy);
    } else {
        hideTooltip();
    }

    const isClickableBadge = found && found.type === "linked_badge" && found.node.linkedSource && found.node.linkedSource.pageId && !found.node.linkedSource.isBroken;
    canvas.style.cursor = isClickableBadge ? "pointer" : (editCursor(screenToCanvas(sx, sy)) || "default");
}

function updateTooltip(sx, sy) {
    if (!hoveredObject) {
        hideTooltip();
        return;
    }

    if (hoveredObject.type === "frame") {
        const f = hoveredObject.frame;
        const duty = f.totalDuty || 0;
        const cap = f.targetCapacity || 1.0;
        const isDeficit = duty > cap + 0.001;
        const dutyColor = isDeficit ? "var(--problem)" : "var(--power)";
        const tierStr = f.sharedTier ? ` [${f.sharedTier}]` : "";

        let html = `
            <div class="tooltip-header">
                <span class="tooltip-title">${escapeHtml((f.sharedMachineName || f.title || "Shared Machine") + tierStr)}</span>
                <span class="tooltip-tier" style="color:var(--input); border-color:var(--input)">SHARED</span>
            </div>
            <div class="tooltip-section">
                <div class="tooltip-row"><span class="tooltip-label">Target Capacity:</span><span class="tooltip-val" style="">${cap.toFixed(2)}x</span></div>
                <div class="tooltip-row"><span class="tooltip-label">Total Duty:</span><span class="tooltip-val" style="color:${dutyColor};">${(duty * 100).toFixed(1)}% (${f.requiredMachines || 1}x)</span></div>
                <div class="tooltip-row"><span class="tooltip-label">Power Consumption:</span><span class="tooltip-val" style="color:var(--output);">${(f.totalEUt || 0).toFixed(1)} EU/t</span></div>
                <div class="tooltip-row"><span class="tooltip-label">Sub-recipes:</span><span class="tooltip-val">${f.containedNodeIds ? f.containedNodeIds.length : 0} nodes</span></div>
                <div class="tooltip-row"><span class="tooltip-label">View Mode:</span><span class="tooltip-val">${f.viewMode || "NORMAL"}</span></div>
            </div>
        `;
        tooltip.innerHTML = html;
        tooltip.classList.remove("hidden");
        positionTooltip(sx, sy);
        return;
    }

    if (hoveredObject.type === "linked_badge") {
        const n = hoveredObject.node;
        const ls = n.linkedSource;
        const bound = (n.outputs && n.outputs[0]) || (n.inputs && n.inputs[0]);
        const boundType = bound?.type;

        let statusColor = "var(--input)";
        let statusTitle = "Linked Junction Source";
        if (ls.isBroken) {
            statusColor = "var(--problem)";
            statusTitle = "Broken Virtual Link";
        } else if (ls.isCircular) {
            statusColor = "var(--muted)";
            statusTitle = "Circular Virtual Link Loop";
        } else if (ls.isStarved) {
            statusColor = "var(--output)";
            statusTitle = "Supply Starvation";
        }

        let html = `
            <div class="tooltip-header">
                <span class="tooltip-title">${statusTitle}</span>
                <span class="tooltip-tier" style="color:${statusColor}; border-color:${statusColor}">LINK</span>
            </div>
            <div class="tooltip-section">
                <div class="tooltip-row"><span class="tooltip-label">Source Page:</span><span class="tooltip-val">${escapeHtml(ls.pageName || ls.pageId || "Unknown")}</span></div>
                <div class="tooltip-row"><span class="tooltip-label">Source Junction:</span><span class="tooltip-val">${escapeHtml(ls.nodeName || ls.nodeId || "Unknown")}</span></div>
        `;

        if (ls.priority && ls.priority > 0) {
            html += `    <div class="tooltip-row"><span class="tooltip-label">Priority:</span><span class="tooltip-val" style="color:var(--output);">P${ls.priority}</span></div>\n`;
        }

        if (ls.metrics) {
            const totalProd = formatRate(ls.metrics.totalProduction || 0, boundType);
            const totalUsage = formatRate(ls.metrics.totalUsage || 0, boundType);
            const available = formatRate(ls.metrics.availableSurplus || 0, boundType);
            const availColor = (ls.metrics.availableSurplus || 0) <= 0 ? "var(--problem)" : "var(--input)";
            html += `
                <div class="tooltip-row"><span class="tooltip-label">Source Production:</span><span class="tooltip-val" style="color:var(--power);">+${totalProd}</span></div>
                <div class="tooltip-row"><span class="tooltip-label">Source Usage:</span><span class="tooltip-val" style="color:var(--output);">${(ls.metrics.totalUsage || 0) > 0 ? "-" : ""}${totalUsage}</span></div>
                <div class="tooltip-row"><span class="tooltip-label">Available Surplus:</span><span class="tooltip-val" style="color:${availColor};">${available}</span></div>
            `;
        }

        if (ls.demandRate !== undefined) {
            const demandStr = formatRate(ls.demandRate || 0, boundType);
            const allocStr = formatRate(ls.allocatedInputRate || 0, boundType);
            html += `
                <div class="tooltip-row"><span class="tooltip-label">Allocated / Demand:</span><span class="tooltip-val">${allocStr} / ${demandStr}</span></div>
            `;
        }

        if (!ls.isBroken && ls.pageId) {
            html += `
                <div class="tooltip-row" style="margin-top:6px; font-size:10px; color:var(--faint); font-style:italic;">
                    Click badge to jump to source page
                </div>
            `;
        }

        html += `</div>`;
        tooltip.innerHTML = html;
        tooltip.classList.remove("hidden");
        positionTooltip(sx, sy);
        return;
    }

    if (hoveredObject.type !== "node") {
        hideTooltip();
        return;
    }

    const n = hoveredObject.node;
    if (n.type === "JUNCTION" || n.type === "PIN") {
        const bound = (n.outputs && n.outputs[0]) || (n.inputs && n.inputs[0]);
        let html = `
            <div class="tooltip-header">
                <span class="tooltip-title">${escapeHtml(n.title || (n.type === "PIN" ? "Boundary Pin" : "Reroute Junction"))}</span>
                <span class="tooltip-tier" style="color:var(--input); border-color:var(--input)">${n.type}</span>
            </div>
        `;
        if (bound) {
            const rateText = formatRate(bound.ratePerSec, bound.type);
            html += `
                <div class="tooltip-section">
                    <div class="tooltip-row"><span class="tooltip-label">Ingredient:</span><span class="tooltip-val">${escapeHtml(bound.displayName || bound.id)}</span></div>
                    <div class="tooltip-row"><span class="tooltip-label">Rate:</span><span class="tooltip-val">${rateText}</span></div>
                </div>
            `;
        }
        if (n.linkedSource) {
            const ls = n.linkedSource;
            const boundType = bound?.type;
            html += `
                <div class="tooltip-section" style="border-top:1px solid var(--line); margin-top:6px; padding-top:6px;">
                    <div class="tooltip-row"><strong style="color:var(--input); font-size:11px;">Linked Supply Source:</strong></div>
                    <div class="tooltip-row"><span class="tooltip-label">Page:</span><span class="tooltip-val">${escapeHtml(ls.pageName || ls.pageId || "Unknown")}</span></div>
            `;
            if (ls.metrics) {
                const totalProd = formatRate(ls.metrics.totalProduction || 0, boundType);
                const totalUsage = formatRate(ls.metrics.totalUsage || 0, boundType);
                const available = formatRate(ls.metrics.availableSurplus || 0, boundType);
                const availColor = (ls.metrics.availableSurplus || 0) <= 0 ? "var(--problem)" : "var(--input)";
                html += `
                    <div class="tooltip-row"><span class="tooltip-label">Total Prod:</span><span class="tooltip-val" style="color:var(--power);">+${totalProd}</span></div>
                    <div class="tooltip-row"><span class="tooltip-label">Total Usage:</span><span class="tooltip-val" style="color:var(--output);">${(ls.metrics.totalUsage || 0) > 0 ? "-" : ""}${totalUsage}</span></div>
                    <div class="tooltip-row"><span class="tooltip-label">Available:</span><span class="tooltip-val" style="color:${availColor};">${available}</span></div>
                `;
            }
            html += `</div>`;
        }
        if (n.exportTargets && n.exportTargets.length > 0) {
            html += `
                <div class="tooltip-section" style="border-top:1px solid var(--line); margin-top:6px; padding-top:6px;">
                    <div class="tooltip-row"><strong style="color:var(--muted); font-size:11px;">Export Targets (${n.exportTargets.length}):</strong></div>
            `;
            for (const target of n.exportTargets) {
                html += `
                    <div class="tooltip-row" style="font-size:10px;">
                        <span class="tooltip-label">${escapeHtml(target.pageName || target.pageId)}:</span>
                        <span class="tooltip-val">Priority ${target.priority}</span>
                    </div>
                `;
            }
            html += `</div>`;
        }
        tooltip.innerHTML = html;
        tooltip.classList.remove("hidden");
        positionTooltip(sx, sy);
        return;
    }

    const m = n.metrics || {};
    let html = `
        <div class="tooltip-header">
            <span class="tooltip-title">${escapeHtml(stripFormatting(n.title || "Machine"))}</span>
            ${n.tier && n.type !== "COMPOUND" ? `<span class="tier" style="border-left-color:${getTierColor(n.tier)}">${escapeHtml(n.tier)}</span>` : ""}
        </div>
        <div class="tooltip-section">
            <div class="tooltip-row"><span class="tooltip-label">Machines</span><span class="tooltip-val">${formatCount(m.machineCount ?? 1).slice(1)}</span></div>
            <div class="tooltip-row"><span class="tooltip-label">Power</span><span class="tooltip-val">${formatPower(m.eut || 0)}</span></div>
            <div class="tooltip-row"><span class="tooltip-label">Time</span><span class="tooltip-val">${trimZeros(String(m.durationSec || 0))} s${m.parallel > 1 ? " · " + m.parallel + " parallel" : ""}</span></div>
            ${m.overclockMode && m.overclockMode !== "STANDARD" ? `<div class="tooltip-row"><span class="tooltip-label">Overclock</span><span class="tooltip-val">${escapeHtml(m.overclockMode.replace(/_/g, " ").toLowerCase())}</span></div>` : ""}
        </div>
    `;
    html += slotList("Inputs", n.inputs, "var(--input)");
    html += slotList("Outputs", n.outputs, "var(--output)");
    html += `<div class="tooltip-hint">Double-click to type the machine count</div>`;

    tooltip.innerHTML = html;
    tooltip.classList.remove("hidden");
    positionTooltip(sx, sy);
}

/** One line per slot: icon, name, amount per run, and rate. Unwired slots are coloured. */
function slotList(title, ports, color) {
    if (!ports || ports.length === 0) return "";
    let html = `<div class="tooltip-io-list"><div class="tooltip-io-title" style="color:${color}">${title}</div>`;
    for (const p of ports) {
        const icon = (p.type === "FLUID" ? "/api/icon/fluid?id=" : "/api/icon/item?id=") + encodeURIComponent(p.id || "");
        html += `
            <div class="tooltip-io-item">
                <span><img src="${icon}" alt="">${escapeHtml(stripFormatting(p.displayName || p.id))} <span class="tooltip-label">×${escapeHtml(formatAmount(p))}</span></span>
                <span class="tooltip-val"${p.wired ? "" : ` style="color:${color}"`}>${formatRate(p.ratePerSec, p.type)}</span>
            </div>`;
    }
    return html + `</div>`;
}

function positionTooltip(sx, sy) {
    const offset = 14;
    let tx = sx + offset;
    let ty = sy + offset;

    const tw = tooltip.offsetWidth;
    const th = tooltip.offsetHeight;
    const ww = canvas.clientWidth;
    const wh = canvas.clientHeight;

    if (tx + tw > ww - 10) tx = sx - tw - offset;
    if (ty + th > wh - 10) ty = sy - th - offset;

    tooltip.style.left = Math.max(10, tx) + "px";
    tooltip.style.top = Math.max(10, ty) + "px";
}

function hideTooltip() {
    tooltip.classList.add("hidden");
}

function escapeHtml(str) {
    return String(str)
        .replace(/&/g, "&amp;")
        .replace(/</g, "&lt;")
        .replace(/>/g, "&gt;")
        .replace(/"/g, "&quot;")
        .replace(/'/g, "&#039;");
}
