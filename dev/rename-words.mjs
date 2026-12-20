// Renames old code words to the words on screen: Frame -> Box, Reroute -> Junction, Inspector -> Details section, AutoRatio -> Balance.
// Strings are never touched (saved keys, lang keys). Safe to run again; run it on a branch made before the rename to bring it in line.
// Usage, from the project folder: node dev/rename-words.mjs
import fs from "node:fs";
import path from "node:path";

const BOX = {
  AddFrames: "AddBoxes", ModifyFrame: "ModifyBox", RemoveFrames: "RemoveBoxes", ResizeFrame: "ResizeBox", FrameAction: "BoxAction",
  STEP_8_GROUP_FRAME: "STEP_8_GROUP_BOX", activeEditingFrameId: "activeEditingBoxId", addFrame: "addBox", addGroupFrame: "addGroupBox",
  applyFrameDrag: "applyBoxDrag", applyFrameResize: "applyBoxResize", autoFitFrame: "autoFitBox", autoRatioFrame: "balanceBox", cFrame: "cBox",
  candidateFrames: "candidateBoxes", captureFramePositions: "captureBoxPositions", capturedFrames: "capturedBoxes", clearFrames: "clearBoxes",
  collapseFrameIntoModule: "collapseBoxIntoModule", collectCapturedFramesFromCandidates: "collectCapturedBoxesFromCandidates", compoundFrame: "compoundBox",
  createFrameAt: "createBoxAt", createFrameFromSelection: "createBoxFromSelection", deleteFrame: "deleteBox", draggingFrame: "draggingBox",
  executeFrameAction: "executeBoxAction", expandedFrames: "expandedBoxes", findCandidateFrames: "findCandidateBoxes", findCompoundFrame: "findCompoundBox",
  findFrameById: "findBoxById", findFrameEnclosingNode: "findBoxEnclosingNode", findTargetFrame: "findTargetBox", findTightestFrame: "findTightestBox",
  frameAtScreenCenter: "boxAtScreenCenter", frameDeltas: "boxDeltas", frameEditDialog: "boxEditDialog", frameId: "boxId", frameIds: "boxIds",
  frameList: "boxList", frameNodes: "boxNodes", getFrames: "getBoxes", handleBundleConnectToFrame: "handleBundleConnectToBox",
  handleFrameHeaderClick: "handleBoxHeaderClick", isCompoundFrame: "isCompoundBox", isFrameCollapseButtonGlowing: "isBoxCollapseButtonGlowing",
  isFrameSelected: "isBoxSelected", isFrameStrictlyInside: "isBoxStrictlyInside", lastClickedFrame: "lastClickedBox",
  lastFrameHeaderClickTime: "lastBoxHeaderClickTime", newFrame: "newBox", newFrames: "newBoxes", onFrame: "onBox", onGroupFramed: "onBoxCreated",
  openForFrame: "openForBox", openFrameEditDialog: "openBoxEditDialog", origFrameH: "origBoxH", origFrameW: "origBoxW", origFrameX: "origBoxX",
  origFrameY: "origBoxY", origFrameHeight: "origBoxHeight", origFrameWidth: "origBoxWidth", primaryFrame: "primaryBox", removeFrame: "removeBox",
  removedFrames: "removedBoxes", renderFrameTooltips: "renderBoxTooltips", renderFrames: "renderBoxes", renderSingleFrame: "renderSingleBox",
  renderSingleFrameTooltip: "renderSingleBoxTooltip", resizeFrameDir: "resizeBoxDir", resizeFrameStartX: "resizeBoxStartX", resizeFrameStartY: "resizeBoxStartY",
  resizingFrame: "resizingBox", selFrames: "selBoxes", selectFrame: "selectBox", selectedFrameIds: "selectedBoxIds", startFrameResize: "startBoxResize",
  subFrames: "subBoxes", takeFrames: "takeBoxes", targetFrame: "targetBox", tightestFrame: "tightestBox", toggleFrame: "toggleBox",
  transferFramesAndNotes: "transferBoxesAndNotes", renderCardFrame: "renderCardBorder",
};
const JUNCTION = {
  REROUTE_SIZE: "JUNCTION_SIZE", Reroute: "JunctionTip", Reroutes: "Junctions", addRerouteNodeAt: "addJunctionAt", appendRerouteFlowRates: "appendJunctionFlowRates",
  appendRerouteTargetBatch: "appendJunctionTargetBatch", bindRerouteIngredient: "bindJunctionIngredient", bindRerouteStacks: "bindJunctionStacks",
  computeRerouteLayout: "computeJunctionLayout", createReroute: "createJunction", feedingReroute: "feedingJunction", findFeedingRerouteNode: "findFeedingJunction",
  fromFeedsReroute: "fromFeedsJunction", getRerouteIngredient: "getJunctionIngredient", handleRerouteClick: "handleJunctionClick",
  isOutputFeedingReroute: "isOutputFeedingJunction", isReroute: "isJunctionNode", renderRerouteNode: "renderJunction", renderRerouteTooltip: "renderJunctionTooltip",
  setReroute: "setJunction", unbindRerouteIngredient: "unbindJunctionIngredient",
};
const DETAILS = {
  SubInspector: "Section", nodeInspectorPanel: "detailsPanel", pageSettingsInspector: "pageSettingsSection", machineInspector: "machineSection",
  junctionInspector: "junctionSection", getActiveInspector: "getActiveSection", unbindAllSubInspectors: "unbindAllSections",
  onNodeInspectorOpened: "onDetailsOpened", onNodeInspectorClosed: "onDetailsClosed", inspectorTiers: "detailsTiers",
};
const BALANCE = {
  AUTO_RATIO: "BALANCE", MAX_AUTO_RATIO_MACHINE_COUNT: "MAX_BALANCE_COUNT", AutoRatioBottleneckTest: "BalanceBottleneckTest",
  FractionalAutoRatioTest: "FractionalBalanceTest", autoRatioFractionalDefault: "balanceFractionalDefault", autoRatioFromAnchor: "balanceFromAnchor",
  autoRatioHarmonized: "balanceHarmonized", executeGroupAutoRatio: "balanceGroup", isAutoRatioFractionalDefault: "isBalanceFractionalDefault",
  setAutoRatioFractionalDefault: "setBalanceFractionalDefault", onAutoRatioTriggered: "onBalanceTriggered", performAutoRatio: "performBalance",
  performDefaultAutoRatio: "performDefaultBalance", quickAddWireShiftAutoRatio: "quickAddWireShiftBalance", shiftAutoRatio: "shiftBalance",
  testAutoRatioFromAnchorNode: "testBalanceFromAnchorNode", testAutoRatioResolvesChanceAndUpstreamBottlenecks: "testBalanceResolvesChanceAndUpstreamBottlenecks",
  testBidirectionalAutoRatioFromMiddleAnchor: "testBidirectionalBalanceFromMiddleAnchor", testComplexCascadeWithSharedRawMaterialAutoRatio: "testComplexCascadeWithSharedRawMaterialBalance",
  testDownstreamMachineCountGreaterThanOneCeilsInIntegerAutoRatio: "testDownstreamMachineCountGreaterThanOneCeilsInIntegerBalance",
  testFractionalAutoRatioExactDecimals: "testFractionalBalanceExactDecimals",
};
/** Applied to code and comments everywhere. */
const GLOBAL = { ...BOX, ...JUNCTION, ...DETAILS, ...BALANCE };
/** Applied to code only, in files where these short names always mean that thing. */
const BOX_FILES = ["ClientGuiActions", "ClientGuiCanvas", "ClientGuiInput", "ClientGuiWires", "ClientRenderBox", "CoreHistory", "CoreModelBox", "CoreModelGraph",
  "CoreStorageNodes", "CoreSolverModules", "CoreSolverBalance", "CoreModelRecipe", "ClientGuiScreen", "ClientWebJson", "Viewer", "ClientGui", "SharedMachineTest"];
const JUNCTION_FILES = ["ClientGuiActions", "ClientGuiInput", "ClientGuiWires", "CoreModelNode", "BalanceBottleneckTest", "AutoRatioBottleneckTest"];
const LOCAL = {};
for (const f of BOX_FILES) LOCAL[f] = { ...LOCAL[f], frame: "box", frames: "boxes" };
for (const f of JUNCTION_FILES) LOCAL[f] = { ...LOCAL[f], reroute: "junction" };
const FILE_RENAMES = { "AutoRatioBottleneckTest.java": "BalanceBottleneckTest.java", "FractionalAutoRatioTest.java": "FractionalBalanceTest.java" };

/** Splits Java source into [kind, text] pieces: code, comment or string (text blocks, strings and chars). */
function pieces(src) {
  const out = [];
  let i = 0, start = 0;
  const push = (kind, end) => { if (end > start) out.push([kind, src.slice(start, end)]); start = end; };
  while (i < src.length) {
    const c = src[i], n = src[i + 1];
    if (c === "/" && n === "/") { push("code", i); i = src.indexOf("\n", i); if (i < 0) i = src.length; push("comment", i); }
    else if (c === "/" && n === "*") { push("code", i); i = src.indexOf("*/", i + 2) + 2; push("comment", i); }
    else if (src.startsWith('"""', i)) { push("code", i); i = src.indexOf('"""', i + 3) + 3; push("string", i); }
    else if (c === '"' || c === "'") { push("code", i); i++; while (src[i] !== c) i += src[i] === "\\" ? 2 : 1; i++; push("string", i); }
    else i++;
  }
  push("code", i);
  return out;
}
const swap = (text, map) => text.replace(/\b[A-Za-z_][A-Za-z0-9_]*\b/g, t => Object.hasOwn(map, t) ? map[t] : t);

const files = [];
(function walk(p) { for (const f of fs.readdirSync(p)) { const q = path.join(p, f); if (fs.statSync(q).isDirectory()) walk(q); else if (q.endsWith(".java")) files.push(q); } })("src");
let changed = 0;
for (const file of files) {
  const name = path.basename(file, ".java");
  const local = LOCAL[name] ?? {};
  const src = fs.readFileSync(file, "utf8");
  const parts = pieces(src);
  const code = parts.filter(p => p[0] === "code").map(p => p[1]).join(" ");
  const tokens = new Set(code.match(/\b[A-Za-z_][A-Za-z0-9_]*\b/g) ?? []);
  const sources = new Set([...Object.keys(GLOBAL), ...Object.keys(local)].filter(k => tokens.has(k)));
  for (const k of sources) { const to = local[k] ?? GLOBAL[k]; if (tokens.has(to) && !sources.has(to)) console.warn(`clash: ${name}: ${k} -> ${to}, which is already used there`); }
  const out = parts.map(([kind, text]) => kind === "string" ? text : kind === "comment" ? swap(text, GLOBAL) : swap(swap(text, local), GLOBAL)).join("");
  if (out !== src) { fs.writeFileSync(file, out); changed++; }
}
for (const file of files) {
  const to = FILE_RENAMES[path.basename(file)];
  if (to) fs.renameSync(file, path.join(path.dirname(file), to));
}
console.log(`${changed} files changed`);
