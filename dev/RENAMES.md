# Old class names and where they went

In 2026-12 all code moved into one folder, `src/main/java/com/gtceu/calcboard/`. The first word of each file says its area (`Core`, `Client`, `Compat`, `Viewer`, `CalcBoard`). Small classes now sit inside a bigger file: `CoreHistory.MoveNodes` is the class `MoveNodes` in `CoreHistory.java`. Use this table to find something from the author's version or an old note.

Later in 2026-12 each area got a folder and package again, and the names kept their first word: `CoreHistory` is `core/CoreHistory.java` (package `com.gtceu.calcboard.core`), and likewise `client/`, `compat/` and `viewer/`. `CalcBoardMod` and `mixin/` stay at the top.

A second rename later in 2026-12 changed the first words, and the table already uses the new names: `Api*` became `Core*`, `Integration*` became `Viewer*` (AE2 went to `CompatAe2`), `CompatStart` became `CompatStarTech`, and `ClientGuiNode` became `ClientGuiCard`. Notes and commits from before then use the old names.

At the end of 2026-12 small files were joined into a bigger file of their area, without renaming any class: the class keeps its name and package, only its file changed. A class's file is no longer always its name.

| Class | Now in the file |
|---|---|
| `CoreCatalogCapabilities` | `core/CoreCatalog.kt` |
| `CoreCatalogParts` | `core/CoreCatalogAddon.kt` |
| `CoreSolverModules` | `core/CoreSolverWorkspace.kt` |
| `CoreStorageNodes` | `core/CoreStorage.kt` |
| `CoreTasks` | `core/CoreStoragePages.kt` |
| `CoreModelProps` | `core/CoreModelTypes.kt` |
| `CompatGregtechReflection` | `compat/CompatGregtech.kt` |
| `CompatAe2Gui` | `compat/CompatAe2.kt` |
| `CompatGregtechParts` | `compat/CompatGregtechHatches.kt` |
| `CompatGregtechCombustion` | `compat/CompatGregtechTurbines.kt` |
| `CompatSteam` (Thermal Systeams) | `compat/CompatThermal.kt` |
| `ClientWebJson`, `ClientWebIcons` | `client/ClientWeb.kt` |
| `ClientGuiLayout` | `client/ClientGuiCard.kt` |
| `ClientGuiFormat` | `client/ClientRenderTooltips.kt` |
| `ClientGuiDock` | `client/ClientGuiSummary.kt` |
| `ClientGuiHotkeys` | `client/ClientGuiToolbar.kt` |
| `ClientSearchPreview` | `client/ClientSearchDialog.kt` |
| `ClientSearchFilter` | `client/ClientSearch.kt` |
| `ClientDialogPages` | `client/ClientDialogAllPages.kt` |
| `ClientGuiEditors` | `client/ClientGuiWidgets.kt` |
| `ClientTutorialUi` | `client/ClientTutorial.kt` |

| Old (under `com/gtceu/calcboard/`) | New |
|---|---|
| `GregTechCalcBoard` | `CalcBoardMod` |
| `api/bom/BOMDisplayNameResolver` | `CoreCatalogParts.Names` |
| `api/bom/BOMHatchTierMode` | `CoreCatalogParts.HatchTierMode` |
| `api/bom/MultiblockBOMCalculator` | `CoreCatalogParts` |
| `api/bom/MultiblockBOMSummary` | `CoreCatalogParts.Summary` |
| `api/bom/MultiblockStructureCatalog` | `CoreCatalogParts.Structures` |
| `api/bom/MultiblockStructureDef` | `CoreCatalogParts.StructureDef` |
| `api/bom/MultiblockStructurePart` | `CoreCatalogParts.StructurePart` |
| `api/bom/PartCategory` | `CoreCatalogParts.Category` |
| `api/catalog/AddonCategory` | `CoreCatalogAddon.Category` |
| `api/catalog/AddonFactoryRegistry` | `CoreCatalogAddon.Factories` |
| `api/catalog/CategoryCapability` | `CoreCatalogCapabilities.Capability` |
| `api/catalog/CategoryCapabilityMatrix` | `CoreCatalogCapabilities` |
| `api/catalog/DynamicAddonCrawler` | `CoreCatalog.Crawler` |
| `api/catalog/ILevelRecipeProvider` | `CoreCatalog.LevelRecipes` |
| `api/catalog/MachineAddon` | `CoreCatalogAddon` |
| `api/catalog/MachineAddonCatalog` | `CoreCatalogAddon.Catalog` |
| `api/catalog/MultiblockDetector` | `CoreCatalogMultiblocks` |
| `api/catalog/MultiblockMachineInspector` | `CoreCatalogMultiblocks.Inspector` |
| `api/catalog/NativeCatalogSearchHelper` | `CoreCatalog.NativeSearch` |
| `api/catalog/TurbineCatalog` | `CoreCatalog.Turbines` |
| `api/event/CatalogLifecycleEvent` | `CoreModelEvents.CatalogLifecycle` |
| `api/event/FlowGraphEvent` | `CoreModelEvents.Graph` |
| `api/event/MachineAddonRegisterEvent` | `CoreModelEvents.AddonRegister` |
| `api/event/ModAdapterRegisterEvent` | `CoreModelEvents.AdapterRegister` |
| `api/event/RecipeNodeEvent` | `CoreModelEvents.Node` |
| `api/history/BoardCommand` | `CoreHistory.Command` |
| `api/history/ComponentDeleter` | `CoreHistory.Deleter` |
| `api/history/HistoryManager` | `CoreHistory` |
| `api/history/command/AddFramesCommand` | `CoreHistory.AddFrames` |
| `api/history/command/AddNodesCommand` | `CoreHistory.AddNodes` |
| `api/history/command/AddRecipeToSharedFrameCommand` | removed: shared machines are a tag now (`CoreHistory.SetNodes`) |
| `api/history/command/AddStickyNotesCommand` | `CoreHistory.AddNotes` |
| `api/history/command/BatchChangeTierCommand` | `CoreHistory.SetNodes` |
| `api/history/command/CompoundCommand` | `CoreHistory.Compound` |
| `api/history/command/ConnectWireCommand` | `CoreHistory.ConnectWire` |
| `api/history/command/DisconnectWireCommand` | `CoreHistory.DisconnectWire` |
| `api/history/command/ExpandModuleCommand` | `CoreHistory.ExpandModule` |
| `api/history/command/FlipFrameCommand` | removed: shared machines are a tag now (`CoreHistory.SetNodes`) |
| `api/history/command/FlipNodesCommand` | `CoreHistory.FlipNodes` |
| `api/history/command/FrameLayoutSnapshot` | removed: shared machines are a tag now (`CoreHistory.SetNodes`) |
| `api/history/command/GroupModuleCommand` | `CoreHistory.GroupModule` |
| `api/history/command/ModifyFramePropertiesCommand` | `CoreHistory.ModifyFrame` |
| `api/history/command/ModifyNotePropertiesCommand` | removed |
| `api/history/command/ModifyPropertyCommand` | `CoreHistory.ModifyProperty` |
| `api/history/command/MoveComponentsCommand` | `CoreHistory.MoveComponents` |
| `api/history/command/MoveNodesCommand` | `CoreHistory.MoveNodes` |
| `api/history/command/RemoveFramesCommand` | `CoreHistory.RemoveFrames` |
| `api/history/command/RemoveNodesCommand` | `CoreHistory.RemoveNodes` |
| `api/history/command/RemoveRecipeFromSharedFrameCommand` | removed: shared machines are a tag now (`CoreHistory.SetNodes`) |
| `api/history/command/RemoveStickyNotesCommand` | `CoreHistory.RemoveNotes` |
| `api/history/command/ResizeFrameCommand` | `CoreHistory.ResizeFrame` |
| `api/history/command/ResizeStickyNoteCommand` | removed |
| `api/history/command/RestoreLayoutOnUndoCommand` | removed: shared machines are a tag now (`CoreHistory.SetNodes`) |
| `api/history/command/SelectAlternativeCommand` | `CoreHistory.SelectAlternative` |
| `api/history/command/SetFrameViewModeCommand` | removed: shared machines are a tag now (`CoreHistory.SetNodes`) |
| `api/history/command/SetMachineIconCommand` | `CoreHistory.SetNodes` |
| `api/history/command/SwapOreCommand` | `CoreHistory.SetNodes` |
| `api/history/command/SwitchRecipeCommand` | `CoreHistory.SetNodes` |
| `api/history/command/ToggleFrameFoldCommand` | removed: shared machines are a tag now (`CoreHistory.SetNodes`) |
| `api/model/BoundaryPinNode` | `CoreModelPorts.BoundaryPin` |
| `api/model/CanvasGroupFrame` | removed |
| `api/model/CanvasStickyNote` | removed |
| `api/model/CompoundRecipeBuilder` | `CoreModelRecipe.CompoundBuilder` |
| `api/model/CrossPageExportTarget` | `CoreModelPorts.CrossPageTarget` |
| `api/model/FlowGraph` | `CoreModelGraph` |
| `api/model/IngredientStack` | `CoreModelRecipe.Stack` |
| `api/model/ModuleInputPin` | `CoreModelPorts.ModuleInput` |
| `api/model/ModuleOutputPin` | `CoreModelPorts.ModuleOutput` |
| `api/model/NodeAddonHelper` | `CoreModelNodeLogic.Addons` |
| `api/model/NodeHardwarePropertyHelper` | `CoreModelNodeLogic.HardwareProps` |
| `api/model/NodeHardwareReconciler` | `CoreModelNodeLogic.HardwareSync` |
| `api/model/NodeJunctionHelper` | `CoreModelNodeLogic.Junction` |
| `api/model/NodeMultiblockHelper` | `CoreModelNodeLogic.Multiblock` |
| `api/model/NodePerformanceHelper` | `CoreModelNodeLogic.Performance` |
| `api/model/NodePortOriginManager` | `CoreModelNodeLogic.PortOrigins` |
| `api/model/NodePortVisibility` | `CoreModelNodeLogic.PortVisibility` |
| `api/model/NodeRateCalculator` | `CoreModelNodeLogic.Rates` |
| `api/model/NodeSteamHelper` | `CoreModelNodeLogic.Steam` |
| `api/model/NodeWorkstationResolver` | `CoreModelNodeLogic.Workstations` |
| `api/model/PoolViewMode` | `CoreModelTypes.PoolView` |
| `api/model/PortRole` | `CoreModelPorts.Role` |
| `api/model/ProjectedPort` | `CoreModelPorts.Projected` |
| `api/model/RecipeDetails` | `CoreModelRecipe.Details` |
| `api/model/RecipeFingerprint` | `CoreModelRecipe.Fingerprint` |
| `api/model/RecipeNode` | `CoreModelNode` |
| `api/model/RecipeNodeCompoundHelper` | `CoreModelNodeLogic.Compound` |
| `api/model/RecipeNodeReflectorHelper` | `CoreModelNodeLogic.Reflector` |
| `api/model/RecipeSpec` | `CoreModelRecipe.Spec` |
| `api/model/SearchableRecipe` | `CoreModelRecipe.Searchable` |
| `api/model/role/BoundaryPinNodeRole` | `CoreModelRoles.BoundaryPin` |
| `api/model/role/FlowGraphSnapshot` | `CoreModelGraph.Snapshot` |
| `api/model/role/INodeRole` | `CoreModelRoles.Role` |
| `api/model/role/JunctionNodeRole` | `CoreModelRoles.Junction` |
| `api/model/role/MachineNodeRole` | `CoreModelRoles.Machine` |
| `api/model/role/NodeCalculationSnapshot` | `CoreModelRoles.CalcSnapshot` |
| `api/model/role/NodeRoleType` | `CoreModelRoles.Type` |
| `api/model/role/SubPageModuleNodeRole` | `CoreModelRoles.SubPage` |
| `api/preset/CategoryMachinePreset` | `CoreModelPresets.Preset` |
| `api/preset/CategoryMachinePresetManager` | `CoreModelPresets` |
| `api/property/IGraphNodeBadgeProvider` | `CoreModelProps.GraphBadgeProvider` |
| `api/property/INodeBadgeProvider` | `CoreModelProps.BadgeProvider` |
| `api/property/IRecipePropertyExtractor` | `CoreModelProps.Extractor` |
| `api/property/NodeBadge` | `CoreModelProps.Badge` |
| `api/property/NodeBadgeRegistry` | `CoreModelProps.Badges` |
| `api/property/NodeProperties` | `CoreModelProps` |
| `api/property/NodePropertyKey` | `CoreModelProps.Key` |
| `api/property/NodePropertyStore` | `CoreModelProps.Store` |
| `api/property/RecipePropertyExtractorPipeline` | `CoreModelProps.Extractors` |
| `api/solver/AutoRatioBottleneckResolver` | `CoreSolverBalance.Bottlenecks` |
| `api/solver/AutoRatioEngine` | `CoreSolverBalance` |
| `api/solver/AutoRatioFlowTraverser` | `CoreSolverBalance.Traverser` |
| `api/solver/AutoRatioMode` | `CoreSolverBalance.Mode` |
| `api/solver/AutoRatioRelaxationSolver` | `CoreSolverBalance.Relaxation` |
| `api/solver/AutoRatioResult` | `CoreSolverBalance.Result` |
| `api/solver/BalanceSummary` | `CoreSolverSummary.Balance` |
| `api/solver/BatchRunResult` | removed |
| `api/solver/BatchRunSolver` | removed |
| `api/solver/CycleDetector` | `CoreSolverTopology.Cycles` |
| `api/solver/FixedPointEfficiencySolver` | `CoreSolverEfficiency` |
| `api/solver/FlowBalanceMatrixSolver` | `CoreSolverLinear.Matrix` |
| `api/solver/FlowEdgeAllocator` | `CoreSolverEdges` |
| `api/solver/FlowGraphModuleHandler` | `CoreSolverModules` |
| `api/solver/FlowGraphSolver` | `CoreSolver` |
| `api/solver/FlowGraphTopologyAnalyzer` | `CoreSolverTopology` |
| `api/solver/FlowSummaryAggregator` | `CoreSolverSummary` |
| `api/solver/GlobalBalanceAggregator` | `CoreSolverSummary.Global` |
| `api/solver/GlobalBalanceSummary` | `CoreSolverSummary.GlobalSummary` |
| `api/solver/GroupAutoRatioEngine` | `CoreSolverBalance.Group` |
| `api/solver/HarmonizedRatioOptimizer` | `CoreSolverHarmonize` |
| `api/solver/MassBalanceSolver` | `CoreSolverLinear.MassBalance` |
| `api/solver/ModuleBoundaryPins` | `CoreSolverModules.BoundaryPins` |
| `api/solver/OreItems` | `CoreSolverOres.Items` |
| `api/solver/OreLineSwapper` | `CoreSolverOres` |
| `api/solver/ProcessStabilityAnalyzer` | `CoreSolverStability` |
| `api/solver/ProductionETACalculator` | `CoreSolverEta` |
| `api/solver/WorkspaceFlowCoordinator` | `CoreSolverWorkspace` |
| `api/solver/linear/GaussJordanEliminator` | `CoreSolverLinear.GaussJordan` |
| `api/solver/linear/LinearEquationSystem` | `CoreSolverLinear.Equations` |
| `api/solver/linear/TwoStageLinearFlowSolver` | `CoreSolverLinear.TwoStage` |
| `api/spi/IModAdapter` | `CoreMods.Adapter` |
| `api/spi/ModAdapterRegistry` | `CoreMods` |
| `api/spi/extension/IBoosterProvider` | `CoreMods.Boosters` |
| `api/spi/extension/ICapabilityMatrixProvider` | `CoreMods.CapabilityMatrixProvider` |
| `api/spi/extension/ICompoundRecipeProvider` | `CoreMods.CompoundRecipes` |
| `api/spi/extension/IEnergySimulationProvider` | `CoreMods.EnergySimulation` |
| `api/spi/extension/IHardwareAddonProvider` | `CoreMods.HardwareAddons` |
| `api/spi/extension/IModExtension` | `CoreMods.Extension` |
| `api/spi/extension/IMultiblockBOMProvider` | `CoreMods.PartsProvider` |
| `api/spi/extension/IPortProjectionProvider` | `CoreMods.PortProjection` |
| `api/spi/viewer/IRecipeViewerBridge` | `CoreMods.ViewerBridge` |
| `api/spi/viewer/RecipeViewerBridgeRegistry` | `CoreMods.ViewerBridges` |
| `api/storage/BlueprintCodec` | removed with blueprints |
| `api/storage/BlueprintFileManager` | removed with blueprints |
| `api/storage/BlueprintMetadata` | removed with blueprints |
| `api/storage/BlueprintPackage` | removed with blueprints |
| `api/storage/BoardManager` | `CoreStorage` |
| `api/storage/BoardPage` | `CoreStoragePages.Page` |
| `api/storage/BoardPageManager` | `CoreStoragePages` |
| `api/storage/BoardSettings` | `CoreStorageSettings` |
| `api/storage/FolderBlueprintCodec` | removed with blueprints |
| `api/storage/FolderBlueprintPackage` | removed with blueprints |
| `api/storage/IBoardStorageExtension` | `CoreStorage.Extension` |
| `api/storage/IFolderChangeListener` | `CoreStorage.FolderListener` |
| `api/storage/IPageLifecycleListener` | `CoreStorage.PageListener` |
| `api/storage/NodeClipboard` | `CoreStorageNodes.Clipboard` |
| `api/storage/PageType` | `CoreStorage.PageType` |
| `api/storage/RecipeNodeSerializer` | `CoreStorageNodes` |
| `api/storage/WorkspacePageRegistry` | `CoreStorage.PageRegistry` |
| `api/template/MachineHardwareTemplate` | `CoreCatalog.Template` |
| `api/type/BoardGuiScale` | `CoreModelTypes.GuiScale` |
| `api/type/EnergyType` | `CoreModelTypes.Energy` |
| `api/type/FlowSplitMode` | `CoreModelTypes.SplitMode` |
| `api/type/FluidUnitMode` | `CoreModelTypes.FluidUnit` |
| `api/type/GTBoilerTier` | `CoreModelTypes.BoilerTier` |
| `api/type/GTThreadingHelix` | `CoreModelTypes.ThreadingHelix` |
| `api/type/GTVoltageTier` | `CoreModelTypes.Voltage` |
| `api/type/OverclockMode` | `CoreModelTypes.Overclock` |
| `api/type/PowerDisplayMode` | `CoreModelTypes.PowerDisplay` |
| `api/type/RateTimeUnit` | `CoreModelTypes.RateUnit` |
| `api/type/SteamMode` | `CoreModelTypes.SteamMode` |
| `api/type/SupplyMode` | `CoreModelTypes.Supply` |
| `api/type/ToolbarDisplayMode` | `CoreModelTypes.ToolbarMode` |
| `api/type/WireAnimationMode` | `CoreModelTypes.WireAnimation` |
| `api/type/WireColorPreset` | `CoreModelTypes.WireColors` |
| `api/util/ModCompatHelper` | `CoreUtil.ModCompat` |
| `api/util/NumberFormatUtil` | `CoreUtil.Numbers` |
| `api/util/RecipeConversionHelper` | `CoreUtil.RecipeConversion` |
| `client/ClientLevelHelper` | `ClientSearch.LevelRecipes` |
| `client/ClientSaveHelper` | `ClientGui.Saves` |
| `client/command/CalcBoardClientCommands` | `ClientGui.ChatCommands` |
| `client/event/ClientForgeEvents` | `CalcBoardMod.Events` |
| `client/event/ClientModBusEvents` | `CalcBoardMod.Setup` |
| `client/gui/BoardHotkeyHandler` | `ClientGuiHotkeys` |
| `client/gui/BoardInputRouter` | `ClientGuiScreen.InputRouter` |
| `client/gui/BoardNavigationHandler` | `ClientGuiScreen.Navigation` |
| `client/gui/BoardScreen` | `ClientGuiScreen` |
| `client/gui/BoardScreenLayoutHelper` | `ClientGuiScreen.Layout` |
| `client/gui/BoardSelectionModel` | `ClientGuiSelection` |
| `client/gui/BoardWidgetLayerRenderer` | `ClientGuiScreen.Layers` |
| `client/gui/CanvasInteractionHandler` | `ClientGuiInput` |
| `client/gui/action/BoardActionHandler` | `ClientGuiActions` |
| `client/gui/action/NodeProvisioningPipeline` | `ClientGuiActions.Provisioning` |
| `client/gui/action/ToolbarActionHandler` | `ClientGuiActions.Toolbar` |
| `client/gui/api/IBoardActionDispatcher` | removed: use `ClientGuiScreen` (its `actionHandler`, `dialogManager`) |
| `client/gui/api/IBoardScreenContext` | removed: use `ClientGuiScreen` |
| `client/gui/api/IBoardSelectionHandler` | removed: use `ClientGuiScreen.selectionModel` |
| `client/gui/api/IBoardViewportAccessor` | removed: use `ClientGuiScreen` |
| `client/gui/canvas/BoardHudRenderer` | `ClientRender.Hud` |
| `client/gui/canvas/BoardKeybindDispatcher` | `ClientGuiHotkeys.Keybinds` |
| `client/gui/canvas/CanvasWireRenderer` | `ClientRender.Wires` |
| `client/gui/compat/GenericModGuiHandler` | `CompatGui.Generic` |
| `client/gui/compat/IModGuiHandler` | `CompatGui.Handler` |
| `client/gui/compat/InventoryProfilesNextCompat` | `CompatGui.InventoryProfiles` |
| `client/gui/compat/ModGuiHandlerRegistry` | `CompatGui` |
| `client/gui/compat/ae2/Ae2PatternTransferHelper` | `CompatAe2Gui.Transfer` |
| `client/gui/compat/ae2/ClientAe2CraftConfirmHook` | `CompatAe2Gui.CraftConfirm` |
| `client/gui/compat/ae2/ClientAe2PatternTermHook` | `CompatAe2Gui.PatternTerm` |
| `client/gui/compat/ae2/ClientCraftingEtaHolder` | `CompatAe2Gui.Eta` |
| `client/gui/compat/create/CreateBoilerConfigView` | `CompatGui.Create.BoilerView` |
| `client/gui/compat/create/CreateModGuiHandler` | `CompatGui.Create` |
| `client/gui/compat/createdieselgenerators/CreateDieselGeneratorsModGuiHandler` | a lambda in `CompatGui` |
| `client/gui/compat/createnewage/CreateNewAgeModGuiHandler` | `CompatNewAgeGui` |
| `client/gui/compat/gtceu/GTCEuCoilFusionHeaderRenderer` | `CompatGregtechGui.CoilFusionHeader` |
| `client/gui/compat/gtceu/GTCEuHardwareStatusRenderer` | `CompatGregtechGui.HardwareStatus` |
| `client/gui/compat/gtceu/GTCEuMachineDialogHeaderHandler` | `CompatGregtechGui` |
| `client/gui/compat/gtceu/GTCEuMachineDialogHeaderRenderer` | `CompatGregtechGui.HeaderRenderer` |
| `client/gui/compat/gtceu/GTCEuMachineDialogState` | `CompatGregtechGui.DialogState` |
| `client/gui/compat/gtceu/GTCEuModGuiHandler` | `CompatGregtechGui` |
| `client/gui/compat/gtceu/GTCEuNodeCardGuiHandler` | `CompatGregtechGui.NodeCard` |
| `client/gui/compat/gtceu/GTCEuTurbineHeaderRenderer` | `CompatGregtechGui.TurbineHeader` |
| `client/gui/compat/gtceu/StarTHellForgeHeaderRenderer` | `CompatStarTechGui` |
| `client/gui/compat/systeams/SysteamsModGuiHandler` | `CompatThermalGui` (registered for systeams in `CompatGui`) |
| `client/gui/compat/thermal/ThermalModGuiHandler` | `CompatThermalGui` |
| `client/gui/compat/vanilla/VanillaModGuiHandler` | `CompatGui.Vanilla` |
| `client/gui/dialog/AutoConnectFilterDialog` | `ClientDialogAutoConnectFilter` |
| `client/gui/dialog/BatchRunCalculatorDialog` | removed |
| `client/gui/dialog/BoardDialogManager` | `ClientDialog` |
| `client/gui/dialog/BoardSettingsDialog` | `ClientDialogSettings` |
| `client/gui/dialog/CrossPageSourceSearchDialog` | `ClientDialogPages.SourceSearch` |
| `client/gui/dialog/DeletePageConfirmDialog` | `ClientDialog.Confirm` (any question; the delete itself is `ClientDialogPages.delete`) |
| `client/gui/dialog/DiskBlueprintsDialog` | removed with blueprints |
| `client/gui/dialog/ExportBlueprintDialog` | removed with blueprints |
| `client/gui/dialog/ExportFolderDialog` | removed with blueprints |
| `client/gui/dialog/FrameEditDialog` | removed |
| `client/gui/dialog/GlobalBalanceDashboardDialog` | `ClientDialogTotals` |
| `client/gui/dialog/GuideDialog` | `ClientTutorialUi.Guide` |
| `client/gui/dialog/ImportBlueprintDialog` | removed with blueprints |
| `client/gui/dialog/ImportFolderDialog` | removed with blueprints |
| `client/gui/dialog/JunctionSupplyDialog` | `ClientDialogJunction` |
| `client/gui/dialog/MachineConfigDialog` | `ClientDialogMachine` |
| `client/gui/dialog/MachineSelectorDialog` | `ClientDialogMachinePicker` |
| `client/gui/dialog/MultiblockBOMDialog` | `ClientDialogAllPages` (tab Parts) |
| `client/gui/dialog/NoteEditDialog` | removed |
| `client/gui/dialog/PageSettingsDialog` | `ClientDialogPages.Settings` |
| `client/gui/dialog/PatternBindingDialog` | `ClientDialogPages.PatternBinding` |
| `client/gui/dialog/QuickPageSwitcherDialog` | `ClientDialogPages.QuickSwitcher` |
| `client/gui/dialog/RecipeSearchDialog` | `ClientSearchDialog` |
| `client/gui/dialog/RecipeSearchDialogRenderer` | `ClientSearchDialog.Renderer` |
| `client/gui/dialog/RecipeSearchNodeSpawner` | `ClientSearchDialog.Spawner` |
| `client/gui/dialog/SwapOreDialog` | `ClientDialogEdit.SwapOre` |
| `client/gui/dialog/TargetOutputRateDialog` | `ClientDialogEdit.TargetRate` |
| `client/gui/dialog/TemplateCloneDialog` | `ClientDialogEdit.TemplateClone` |
| `client/gui/dialog/TutorialExitConfirmDialog` | `ClientTutorialUi.ExitConfirm` |
| `client/gui/dialog/TutorialLauncherDialog` | `ClientTutorialUi.Launcher` |
| `client/gui/dialog/config/ActiveAddonsView` | `ClientDialogAddons.ActiveAddons` |
| `client/gui/dialog/config/AddonCatalogCardRenderer` | `ClientDialogAddons.Card` |
| `client/gui/dialog/config/AddonCatalogComparator` | `ClientDialogAddons.Sorting` |
| `client/gui/dialog/config/AddonCatalogFilterHelper` | `ClientDialogAddons.FilterHelper` |
| `client/gui/dialog/config/AddonCatalogView` | `ClientDialogAddons.CatalogView` |
| `client/gui/dialog/config/AddonCategoryChipRenderer` | `ClientDialogAddons.CategoryChips` |
| `client/gui/dialog/config/AddonHatchSlotHelper` | `ClientDialogAddons.HatchSlots` |
| `client/gui/dialog/config/BacteriaStatsConfigView` | `ClientDialogMachineViews.Bacteria` |
| `client/gui/dialog/config/CustomAddonBuilderView` | `ClientDialogAddons.CustomAddon` |
| `client/gui/dialog/config/MCFConfigView` | `ClientDialogMachineViews.Mcf` |
| `client/gui/dialog/config/RecipeOverrideView` | `ClientDialogMachineViews.RecipeOverride` |
| `client/gui/dialog/config/ThreadingHelixView` | `ClientDialogMachineViews.ThreadingHelix` |
| `client/gui/dialog/modal/IBoardModal` | `ClientDialog.Modal` |
| `client/gui/dialog/modal/ModalId` | `ClientDialog.ModalId` |
| `client/gui/dialog/modal/ModalRenderContext` | `ClientDialog.ModalContext` |
| `client/gui/dialog/modal/ModalStack` | `ClientDialog.ModalStack` |
| `client/gui/dialog/settings/AbstractSettingsTab` | `ClientDialogSettings.BaseTab` |
| `client/gui/dialog/settings/HudSettingsTab` | `ClientDialogSettings.Hud` |
| `client/gui/dialog/settings/ISettingsTab` | `ClientDialogSettings.Tab` |
| `client/gui/dialog/settings/PresetsSettingsTab` | `ClientDialogSettings.Presets` |
| `client/gui/dialog/settings/RatioSettingsTab` | `ClientDialogSettings.Ratio` |
| `client/gui/dialog/settings/UnitsSettingsTab` | `ClientDialogSettings.Units` |
| `client/gui/dialog/settings/WebSettingsTab` | `ClientDialogSettings.Web` |
| `client/gui/dialog/settings/WiresSettingsTab` | `ClientDialogSettings.Wires` |
| `client/gui/editor/InlineTextEditor` | `ClientGuiEditors` |
| `client/gui/editor/NodeCountEditor` | `ClientGuiEditors.Count` |
| `client/gui/editor/NodeNameEditor` | `ClientGuiEditors.Name` |
| `client/gui/editor/NodeParallelEditor` | `ClientGuiEditors.Parallel` |
| `client/gui/editor/NodeTargetBatchEditor` | `ClientGuiEditors.TargetBatch` |
| `client/gui/export/FlowImageBounds` | `ClientGui.ImageBounds` |
| `client/gui/export/FlowPngExporter` | `ClientGui.PngExporter` |
| `client/gui/export/PngClipboard` | `ClientGui.PngClipboard` |
| `client/gui/inspector/BoundaryPinInspector` | `ClientDialogDetails.BoundaryPin` |
| `client/gui/inspector/CompositeNodeInspector` | `ClientDialogDetails.Composite` |
| `client/gui/inspector/INodeSubInspector` | `ClientDialogDetails.SubInspector` |
| `client/gui/inspector/JunctionNodeInspector` | `ClientDialogDetails.Junction` |
| `client/gui/inspector/MachineNodeInspector` | `ClientDialogDetails.Machine` |
| `client/gui/inspector/NodeInspectorRegistry` | `ClientDialogDetails` |
| `client/gui/inspector/PageSettingsInspector` | `ClientDialogDetails.PageSettings` |
| `client/gui/inspector/section/BacteriaStatsSection` | `ClientDialogDetailsSections.BacteriaStats` |
| `client/gui/inspector/section/BoilerThrottleSection` | `ClientDialogDetailsSections.BoilerThrottle` |
| `client/gui/inspector/section/HardwareConfigSection` | `ClientDialogDetailsSections.HardwareConfig` |
| `client/gui/inspector/section/HellForgeHeatSection` | `ClientDialogDetailsSections.HellForgeHeat` |
| `client/gui/inspector/section/IInspectorSection` | `ClientDialogDetailsSections.Section` |
| `client/gui/inspector/section/InspectorHeaderSection` | `ClientDialogDetailsSections.Header` |
| `client/gui/inspector/section/MachineCountSection` | `ClientDialogDetailsSections.MachineCount` |
| `client/gui/inspector/section/MultiblockEnergyHatchSection` | `ClientDialogDetailsSections.EnergyHatch` |
| `client/gui/inspector/section/OverclockModeSection` | `ClientDialogDetailsSections.OverclockMode` |
| `client/gui/inspector/section/SingleblockTierSection` | `ClientDialogDetailsSections.SingleblockTier` |
| `client/gui/inspector/section/StatsSummarySection` | `ClientDialogDetailsSections.StatsSummary` |
| `client/gui/inspector/section/SteamModeSection` | `ClientDialogDetailsSections.SteamMode` |
| `client/gui/inspector/section/SubPageModuleSection` | `ClientDialogDetailsSections.SubPageModule` |
| `client/gui/interaction/CanvasBundleWiringHandler` | `ClientGuiWires.Bundle` |
| `client/gui/interaction/CanvasContextMenuManager` | `ClientGuiCanvas.ContextMenu` |
| `client/gui/interaction/CanvasFrameInteractionHandler` | removed |
| `client/gui/interaction/CanvasNoteInteractionHandler` | removed |
| `client/gui/interaction/CanvasPanZoomHandler` | `ClientGuiCanvas.PanZoom` |
| `client/gui/interaction/CanvasQuickAddMarkerHandler` | `ClientGuiCanvas.QuickAdd` |
| `client/gui/interaction/CanvasSelectionHandler` | `ClientGuiCanvas.Selection` |
| `client/gui/interaction/CanvasSingleWireHandler` | `ClientGuiWires.Single` |
| `client/gui/interaction/CanvasWireConnectionHelper` | `ClientGuiWires.Connection` |
| `client/gui/interaction/CanvasWireInteractionHandler` | `ClientGuiWires.Interaction` |
| `client/gui/interaction/EmbeddedPanelInteractionHandler` | `ClientGuiCanvas.EmbeddedPanel` |
| `client/gui/interaction/state/CanvasBoxSelectingState` | `ClientGuiInput.BoxSelecting` |
| `client/gui/interaction/state/CanvasFrameInteractingState` | `ClientGuiInput.FrameInteracting` |
| `client/gui/interaction/state/CanvasIdleState` | `ClientGuiInput.Idle` |
| `client/gui/interaction/state/CanvasInteractionContext` | `ClientGuiInput.Context` |
| `client/gui/interaction/state/CanvasInteractionState` | `ClientGuiInput.State` |
| `client/gui/interaction/state/CanvasNodeDraggingState` | `ClientGuiInput.NodeDragging` |
| `client/gui/interaction/state/CanvasNodeResizingState` | `ClientGuiInput.NodeResizing` |
| `client/gui/interaction/state/CanvasNoteInteractingState` | `ClientGuiInput.NoteInteracting` |
| `client/gui/interaction/state/CanvasPanningState` | `ClientGuiInput.Panning` |
| `client/gui/interaction/state/CanvasStateMachine` | `ClientGuiInput.StateMachine` |
| `client/gui/interaction/state/CanvasWireConnectingState` | `ClientGuiInput.WireConnecting` |
| `client/gui/layout/NodeLayoutBounds` | `ClientGuiLayout.Bounds` |
| `client/gui/layout/NodeLayoutCalculator` | `ClientGuiLayout` |
| `client/gui/layout/SubCardLayoutBounds` | `ClientGuiLayout.SubCardBounds` |
| `client/gui/layout/SubCardLayoutCalculator` | `ClientGuiLayout.SubCard` |
| `client/gui/model/PortRef` | `ClientGui.PortRef` |
| `client/gui/render/BoardCanvasRenderer` | `ClientRender.Canvas` |
| `client/gui/render/BoardTooltipRenderer` | `ClientRenderTooltips.Board` |
| `client/gui/render/BoundaryPinTooltipRenderer` | `ClientRenderTooltips.BoundaryPin` |
| `client/gui/render/CanvasGroupFrameRenderer` | removed |
| `client/gui/render/CanvasStickyNoteRenderer` | removed |
| `client/gui/render/ConnectionRenderer` | `ClientRender.Connections` |
| `client/gui/render/EmbeddedPanelRenderer` | `ClientRenderPanel` |
| `client/gui/render/ExportRenderScope` | `ClientRender.ExportScope` |
| `client/gui/render/IngredientRenderer` | `ClientRender.Ingredients` |
| `client/gui/render/NodeCardRenderer` | `ClientRenderCard` |
| `client/gui/render/NodeCardTextCache` | `ClientRenderCard.TextCache` |
| `client/gui/render/NodeControlsTooltipRenderer` | `ClientRenderTooltips.NodeControls` |
| `client/gui/render/NodePortTooltipRenderer` | `ClientRenderTooltips.NodePort` |
| `client/gui/render/ParticleBatchingEngine` | `ClientRender.Particles` |
| `client/gui/render/QuickAddMarkerTooltipRenderer` | `ClientRenderTooltips.QuickAdd` |
| `client/gui/render/RerouteTooltipRenderer` | `ClientRenderTooltips.Reroute` |
| `client/gui/render/WireSpatialIndex` | `ClientRender.WireIndex` |
| `client/gui/search/IndexedRecipeSource` | `ClientSearch.Source` |
| `client/gui/search/RecipeFilterConfig` | `ClientSearchFilter.Config` |
| `client/gui/search/RecipeFilterDialog` | `ClientSearchFilter` |
| `client/gui/search/RecipeHoverPreviewRenderer` | `ClientSearchPreview` |
| `client/gui/search/RecipeSearchCacheManager` | `ClientSearch.Cache` |
| `client/gui/search/RecipeSearchEngine` | `ClientSearch` |
| `client/gui/search/RecipeSearchQueryEngine` | `ClientSearch.Query` |
| `client/gui/search/spec/AndSpecification` | `ClientSearch.And` |
| `client/gui/search/spec/CategoryBlacklistSpecification` | `ClientSearch.CategoryBlacklist` |
| `client/gui/search/spec/FavoriteOnlySpecification` | `ClientSearch.FavoriteOnly` |
| `client/gui/search/spec/NotSpecification` | `ClientSearch.Not` |
| `client/gui/search/spec/OrSpecification` | `ClientSearch.Or` |
| `client/gui/search/spec/ParsedQuerySpecification` | `ClientSearch.QuerySpec` |
| `client/gui/search/spec/RecipeQuerySpecificationBuilder` | `ClientSearch.SpecBuilder` |
| `client/gui/search/spec/RecipeSpecification` | `ClientSearch.Spec` |
| `client/gui/search/spec/SearchExecutionContext` | `ClientSearch.ExecContext` |
| `client/gui/search/spec/SupportedRecipeSpecification` | `ClientSearch.Supported` |
| `client/gui/tutorial/ContextualNudgeManager` | `ClientTutorial.Nudges` |
| `client/gui/tutorial/ContextualNudgeToast` | `ClientTutorial.NudgeToast` |
| `client/gui/tutorial/TutorialManager` | `ClientTutorial` |
| `client/gui/tutorial/TutorialOverlay` | `ClientTutorialUi.Overlay` |
| `client/gui/tutorial/TutorialStep` | `ClientTutorial.Step` |
| `client/gui/tutorial/TutorialTrackRegistry` | `ClientTutorialTracks` |
| `client/gui/tutorial/WelcomeTutorialDialog` | `ClientTutorialUi.Welcome` |
| `client/gui/tutorial/model/ContextualNudge` | `ClientTutorial.Nudge` |
| `client/gui/tutorial/model/ITutorialChapter` | `ClientTutorial.Chapter` |
| `client/gui/tutorial/model/NudgeTriggerType` | `ClientTutorial.NudgeTrigger` |
| `client/gui/tutorial/model/TutorialChapterStepDef` | `ClientTutorial.StepDef` |
| `client/gui/tutorial/model/TutorialTrackType` | `ClientTutorial.TrackType` |
| `client/gui/util/BoardScissorHelper` | `ClientGui.Scissor` |
| `client/gui/util/BoardViewportTransform` | `ClientGui.ViewportTransform` |
| `client/gui/util/ConfirmLinkHelper` | `ClientGui.ConfirmLink` |
| `client/gui/util/FormatUtil` | `ClientGuiFormat` |
| `client/gui/util/OklabColorUtil` | `ClientGui.Colors` |
| `client/gui/util/RenderProfiler` | `ClientGui.Profiler` |
| `client/gui/util/TargetRateParser` | `ClientGui.RateParser` |
| `client/gui/widget/AdaptiveStatusBar` | `ClientGuiWidgets.StatusBar` |
| `client/gui/widget/BoardMultiLineEditBox` | `ClientGuiWidgets.BoardEditBox` |
| `client/gui/widget/BoardToast` | `ClientGuiWidgets.Notice` |
| `client/gui/widget/FavoritesDockWidget` | removed with the Favorites tab |
| `client/gui/widget/HiddenPortsPopup` | removed |
| `client/gui/widget/HotkeyHudWidget` | `ClientGuiWidgets.HotkeyHud` |
| `client/gui/widget/IFavoritesDockHandler` | removed with the Favorites tab |
| `client/gui/widget/ItemContributionPopup` | `ClientGuiWidgets.ContributionPopup` |
| `client/gui/widget/LeftActivityBarWidget` | removed: its buttons are in **More**, pages are a tab of `ClientGuiDock` |
| `client/gui/widget/NodeInspectorPanel` | `ClientGuiWidgets.DetailsPanel` |
| `client/gui/widget/NodeTierChangeHandler` | `ClientGuiCard.TierChange` |
| `client/gui/widget/NodeWidget` | `ClientGuiCard` |
| `client/gui/widget/NodeWidgetInteractionHandler` | `ClientGuiCard.Interaction` |
| `client/gui/widget/PageBrowserDrawer` | `ClientGuiPages.Browser` (the Pages tab of `ClientGuiDock`) |
| `client/gui/widget/PageBrowserDrawerRenderer` | `ClientGuiPages.BrowserRenderer` |
| `client/gui/widget/PageBrowserTreeModel` | `ClientGuiPages.Tree` |
| `client/gui/widget/PageTabBarWidget` | `ClientGuiPages.Tabs` |
| `client/gui/widget/SelectionFloatingToolbarWidget` | `ClientGuiWidgets.SelectionBar` |
| `client/gui/widget/SummaryOverlay` | `ClientGuiSummary` |
| `client/gui/widget/ToolbarWidget` | `ClientGuiToolbar` |
| `client/key/KeyBindings` | `CalcBoardMod.Keys` |
| `client/storage/ClientPreferenceManager` | `ClientPrefs` |
| `client/util/ClientSafetyHelper` | `ClientGui.Safety` |
| `client/web/BoardEdits` | `ClientWeb.Edits` |
| `client/web/BoardJsonSerializer` | `ClientWebJson` |
| `client/web/GameThread` | `ClientWeb.GameThread` |
| `client/web/IconDiskCache` | `ClientWebIcons.DiskCache` |
| `client/web/IconPrewarmer` | `ClientWebIcons.Prewarmer` |
| `client/web/LocalWebServerDaemon` | `ClientWeb` |
| `client/web/MicroIconRenderer` | `ClientWebIcons.Renderer` |
| `client/web/WebSyncEventBus` | `ClientWeb.SyncBus` |
| `compat/ModAdapterBootstrap` | `Compat` |
| `compat/RecipeCategoryClassifier` | `Compat.Categories` |
| `compat/create/AbstractKineticModAdapter` | `Compat.KineticAdapter` |
| `compat/create/CreateModAdapter` | `CompatCreate` |
| `compat/create/CreateProperties` | `CompatCreate.Properties` |
| `compat/create/CreateRecipeHandler` | `CompatCreate.Recipes` |
| `compat/create/CreateSequencedRecipeExtractor` | `CompatCreate.Sequenced` |
| `compat/create/CreateStressHelper` | `CompatCreate.Stress` |
| `compat/create/KineticCategory` | `CompatCreate.Kinetic` |
| `compat/create/addon/CreateHeaterAddon` | `CompatCreate.HeaterAddon` |
| `compat/create/extractor/CreateKineticRpmExtractor` | `CompatCreate.RpmExtractor` |
| `compat/createdieselgenerators/CDGRecipeHandler` | `CompatCreate.Diesel.Recipes` |
| `compat/createdieselgenerators/CreateDieselGeneratorsModAdapter` | `CompatCreate.Diesel` |
| `compat/createnewage/CreateNewAgeAddonCrawler` | `CompatNewAge.Crawler` |
| `compat/createnewage/CreateNewAgeModAdapter` | `CompatNewAge` |
| `compat/createnewage/CreateNewAgeRecipeHandler` | `CompatNewAge.Recipes` |
| `compat/createnewage/addon/CreateMagnetAddon` | `CompatNewAge.MagnetAddon` |
| `compat/gtceu/GTCEuAddonCrawler` | `CompatGregtechAddons.Crawler` |
| `compat/gtceu/GTCEuIngredientParser` | `CompatGregtechRecipes.Ingredients` |
| `compat/gtceu/GTCEuLayeredRecipeExtractor` | `CompatGregtechRecipes.Layered` |
| `compat/gtceu/GTCEuModAdapter` | `CompatGregtech` |
| `compat/gtceu/GTCEuProperties` | `CompatGregtech.Properties` |
| `compat/gtceu/GTCEuRecipeDetailExtractor` | `CompatGregtechRecipes.Details` |
| `compat/gtceu/GTCEuRecipeHandler` | `CompatGregtechRecipes.Handler` |
| `compat/gtceu/GTTurbineHelper` | `CompatGregtechTurbines` |
| `compat/gtceu/addon/GTCoilAddon` | `CompatGregtechAddons.Coil` |
| `compat/gtceu/addon/GTEnergyHatchAddon` | `CompatGregtechAddons.EnergyHatch` |
| `compat/gtceu/addon/GTHatchAddon` | `CompatGregtechAddons.Hatch` |
| `compat/gtceu/addon/GTParallelHatchAddon` | `CompatGregtechAddons.ParallelHatch` |
| `compat/gtceu/addon/GTReflectorAddon` | `CompatGregtechAddons.Reflector` |
| `compat/gtceu/addon/GTRotorAddon` | `CompatGregtechAddons.Rotor` |
| `compat/gtceu/badge/GTBadgeProvider` | `CompatGregtech.Badges` |
| `compat/gtceu/extractor/GTCEuCircuitNumberExtractor` | `CompatGregtech.CircuitExtractor` |
| `compat/gtceu/extractor/GTCEuCleanroomExtractor` | `CompatGregtech.CleanroomExtractor` |
| `compat/gtceu/extractor/GTCEuEbfTemperatureExtractor` | `CompatGregtech.EbfExtractor` |
| `compat/gtceu/extractor/GTCEuFusionStartEnergyExtractor` | `CompatGregtech.FusionEnergyExtractor` |
| `compat/gtceu/handler/GTAddonCompatibilityHandler` | `CompatGregtechAddons.Compatibility` |
| `compat/gtceu/handler/GTAddonLifecycleHandler` | `CompatGregtechAddons.Lifecycle` |
| `compat/gtceu/handler/GTCombustionAddonHelper` | `CompatGregtechCombustion.Addon` |
| `compat/gtceu/handler/GTEnergyHatchCalculator` | `CompatGregtechHatches.EnergyCalculator` |
| `compat/gtceu/handler/GTMufflerMaintenanceHelper` | `CompatGregtechMachines.Muffler` |
| `compat/gtceu/handler/GTNodeValidator` | `CompatGregtechMachines.Validator` |
| `compat/gtceu/handler/GTWorkstationSelector` | `CompatGregtechMachines.WorkstationSelector` |
| `compat/gtceu/helper/CoilHelper` | `CompatGregtechHardware.Coils` |
| `compat/gtceu/helper/EnergyHatchHelper` | `CompatGregtechHatches.EnergyHatches` |
| `compat/gtceu/helper/GTCEuBOMHelper` | `CompatGregtechParts` |
| `compat/gtceu/helper/GTCEuCapabilityScanner` | `CompatGregtechMachines.Capabilities` |
| `compat/gtceu/helper/GTCEuCoilModifierHelper` | `CompatGregtechHardware.CoilModifiers` |
| `compat/gtceu/helper/GTCEuMachineAnalyzer` | `CompatGregtechMachines.Analyzer` |
| `compat/gtceu/helper/GTCEuMachineLifecycleHandler` | `CompatGregtechMachines.Lifecycle` |
| `compat/gtceu/helper/GTCEuMultiblockScanner` | `CompatGregtechMultiblocks.Scanner` |
| `compat/gtceu/helper/GTCEuMultiblockStructureScanner` | `CompatGregtechMultiblocks.StructureScanner` |
| `compat/gtceu/helper/GTCEuOverclockHelper` | `CompatGregtechMachines.Overclock` |
| `compat/gtceu/helper/GTCEuPatternScanner` | `CompatGregtechMultiblocks.Patterns` |
| `compat/gtceu/helper/GTCEuReflectionBridge` | `CompatGregtechReflection` |
| `compat/gtceu/helper/GTCEuWorkstationResolver` | `CompatGregtechMachines.Workstations` |
| `compat/gtceu/helper/GTCombustionHelper` | `CompatGregtechCombustion` |
| `compat/gtceu/helper/GTHatchHelper` | `CompatGregtechHatches.Hatches` |
| `compat/gtceu/helper/ParallelHelper` | `CompatGregtechHardware.Parallel` |
| `compat/gtceu/helper/ReflectorHelper` | `CompatGregtechHardware.Reflectors` |
| `compat/gtceu/helper/TurbineRotorHelper` | `CompatGregtechTurbines.Rotors` |
| `compat/gtceu/model/GTMachineArchetype` | `CompatGregtech.Archetype` |
| `compat/gtceu/model/GTPlasmaTurbineModel` | `CompatGregtechTurbines.Plasma` |
| `compat/gtceu/model/mcf/MCFFuel` | `CompatGregtechMcf.Fuel` |
| `compat/gtceu/model/mcf/MCFModuleSlot` | `CompatGregtechMcf.Slot` |
| `compat/gtceu/model/mcf/MCFModuleType` | `CompatGregtechMcf.ModuleType` |
| `compat/gtceu/model/mcf/MCFSlotConfiguration` | `CompatGregtechMcf.SlotConfig` |
| `compat/gtceu/physics/GTBoilerPhysics` | `CompatGregtechPower.Boilers` |
| `compat/gtceu/physics/GTFusionHelper` | `CompatGregtechHardware.Fusion` |
| `compat/gtceu/physics/GTMultiblockBOMResolver` | `CompatGregtechMultiblocks.PartsResolver` |
| `compat/gtceu/physics/GTPowerCalculator` | `CompatGregtechPower` |
| `compat/gtceu/physics/GTTurbinePhysics` | `CompatGregtechTurbines` |
| `compat/gtceu/projection/GTCEuPortProjector` | `CompatGregtech.Ports` |
| `compat/start/StarTAddonCrawler` | `CompatStarTech.Crawler` |
| `compat/start/StarTBacterialProperties` | `CompatStarTech.Bacteria` |
| `compat/start/StarTHellForgeHelper` | `CompatStarTech.HellForge` |
| `compat/start/StarTModAdapter` | `CompatStarTech` |
| `compat/start/StarTProperties` | `CompatStarTech.Properties` |
| `compat/start/StarTReflectionBridge` | `CompatStarTech.Reflection` |
| `compat/start/StarTTurbineHelper` | `CompatStarTech.Turbines` |
| `compat/start/helper/RecipeNodeThreadingHelper` | `CompatStarTech.Threading` |
| `compat/start/model/NodeThreadingConfig` | `CompatStarTech.ThreadingConfig` |
| `compat/start/projection/StarTPortProjector` | `CompatStarTech.Ports` |
| `compat/systeams/SysteamsModAdapter` | `CompatSteam` |
| `compat/systeams/SysteamsRecipeHandler` | `CompatSteam.Recipes` |
| `compat/thermal/ThermalAddonCrawler` | `CompatThermal.Crawler` |
| `compat/thermal/ThermalModAdapter` | `CompatThermal` |
| `compat/thermal/ThermalProperties` | `CompatThermal.Properties` |
| `compat/thermal/ThermalRecipeHandler` | `CompatThermal.Recipes` |
| `compat/thermal/addon/ThermalAugmentAddon` | `CompatThermal.AugmentAddon` |
| `compat/thermal/helper/ThermalAugmentHelper` | `CompatThermal.Augments` |
| `compat/vanilla/VanillaModAdapter` | `Compat.Vanilla` |
| `config/CalcBoardClientConfig` | `CalcBoardMod.Config` |
| `integration/ae2/evaluator/Ae2CraftingPlanEvaluator` | `CompatAe2.PlanEvaluator` |
| `integration/ae2/evaluator/PageDurationEvaluator` | `CompatAe2.PageDuration` |
| `integration/ae2/generator/Ae2PatternPageGenerator` | `CompatAe2.PageGenerator` |
| `integration/ae2/model/Ae2PlanEvaluationResult` | `CompatAe2.PlanResult` |
| `integration/ae2/model/Ae2PlanStep` | `CompatAe2.PlanStep` |
| `integration/ae2/model/PageProcessingSpec` | `CompatAe2.ProcessingSpec` |
| `integration/ae2/model/PatternBindingEntry` | `CompatAe2.Binding` |
| `integration/ae2/model/PatternId` | `CompatAe2.PatternId` |
| `integration/ae2/registry/PatternGraphRegistry` | `CompatAe2.Patterns` |
| `integration/emi/BoardEmiDragDropHandler` | `ViewerEmi.DragDrop` |
| `integration/emi/BoardEmiRecipeHandler` | `ViewerEmi.RecipeHandler` |
| `integration/emi/BoardMenu` | `ViewerEmiMenu` |
| `integration/emi/CalcBoardEmiPlugin` | `ViewerEmi` |
| `integration/emi/EmiFavoritesDockImpl` | removed with the Favorites tab |
| `integration/emi/EmiFavoritesDockRenderer` | removed with the Favorites tab |
| `integration/emi/EmiFavoritesNodeSpawner` | removed with the Favorites tab |
| `integration/emi/EmiLifecycleHook` | `ViewerEmi.Lifecycle` |
| `integration/emi/EmiPreviewWidgetHolder` | `ViewerEmi.PreviewWidget` |
| `integration/emi/EmiRecipeConverter` | `ViewerEmi.Converter` |
| `integration/emi/EmiRecipeDetailsExtractor` | `ViewerEmi.Details` |
| `integration/emi/EmiRecipeSearchIndexer` | `ViewerEmi.Indexer` |
| `integration/emi/EmiRecipeViewerAdapter` | `ViewerEmiAdapter` |
| `integration/emi/EmiRecipeViewerBridge` | `ViewerEmiBridge` |
| `integration/emi/EmiSearchHelper` | `ViewerEmi.Search` |
| `integration/emi/EmiSlotChanceExtractor` | `ViewerEmi.Chances` |
| `integration/emi/EmiStackHelper` | `ViewerEmi.Stacks` |
| `integration/emi/EmiStepRecipeDetector` | `ViewerEmi.StepDetector` |
| `integration/emi/ModMenus` | `ViewerEmiMenu.Types` |
| `integration/emi/MultiblockBOMEmiRecipe` | `ViewerEmi.PartsRecipe` |
| `integration/jei/CalcBoardJeiPlugin` | `ViewerJei` |
| `integration/jei/JeiPlusPlusHelper` | `ViewerJei.PlusPlus` |
| `integration/jei/JeiRecipeConverter` | `ViewerJei.Converter` |
| `integration/jei/JeiRecipeLayoutCollector` | `ViewerJei.Layouts` |
| `integration/jei/JeiRecipeSearchIndexer` | `ViewerJei.Indexer` |
| `integration/jei/JeiRecipeViewerAdapter` | `ViewerJeiAdapter` |
| `integration/jei/JeiRecipeViewerBridge` | `ViewerJeiBridge` |
| `integration/jei/JeiRecipeWrapper` | `ViewerJei.Wrapper` |
| `integration/jei/JeiUnofficialHelper` | `ViewerJei.Unofficial` |
| `integration/spi/IRecipeViewerAdapter` | `Integration.Adapter` |
| `integration/spi/RecipeViewerRegistry` | `Integration` |
| `integration/vanilla/VanillaRecipeViewerAdapter` | `Integration.Vanilla` |
| `compat/IModAdapter` | removed (use `CoreMods.Adapter`) |
| `compat/ModAdapterRegistry` | removed (use `CoreMods`) |
| test `api/solver/fuzz/RandomFlowGraphGenerator` | test `TestRandomGraphs` |
| test `client/gui/interaction/CanvasInteractionFuzzer` | test `TestCanvasFuzzer` |
| test `client/gui/interaction/CanvasTestHarness` | test `TestCanvasHarness` |
| test `client/gui/interaction/NodeHardwareSnapshot` | test `TestHardwareSnapshot` |
| test `client/gui/interaction/NodeHardwareTransitionFuzzer` | test `TestHardwareFuzzer` |
| test `testutil/MinecraftBootstrapExtension` | test `TestMinecraftBootstrap` |
| test `testutil/SimulatedGTEnvironment` | test `TestGTEnvironment` |
| `ClientDialogDetailsSections` | `ClientDialogDetails.Sections` |
| `ClientDialogMachinePicker` | `ClientDialogMachine.Picker` |
| `ClientDialogSettings` | `ClientDialogTools.Settings` |
| `ClientDialogTotals` | `ClientDialogAllPages` (tab Totals) |
| `ClientDialogBatchRun` | removed |
| `ClientDialogAutoConnectFilter` | `ClientDialogTools.AutoConnect` |
| `ClientTutorialTracks` | `ClientTutorial.Tracks` |
| `ClientRenderPanel` | removed |
| `ClientPrefs` | `ClientGui.Prefs` |
| `ClientGuiSelection` | `ClientGui.Selection` |
| `CompatStarTechGui` | `CompatGui.StarTech` |
| `CompatThermalGui` | `CompatGui.Thermal` |
| `CompatNewAgeGui` | `CompatGui.NewAge` |
| `CompatGregtechMcf` | `CompatGregtechMultiblocks.Mcf` |
| `CoreStorageSettings` | `CoreStorage.Settings` |
| `CoreModelPorts` | `CoreModelTypes.Ports` |
| `CoreModelEvents` | `CoreModelTypes.Events` |
| `CoreModelPresets` | `CoreModelTypes.Presets` |
| `CoreSolverBatch` | removed |
| `CompatCreateGui` | `CompatGui.Create` |
| `CompatDiesel` | `CompatCreate.Diesel` |
| `ViewerJeiConverter` | `ViewerJei.Converter` |
| `ViewerEmiConverter` | `ViewerEmi.Converter` |
| `CoreCatalogCrawler` | `CoreCatalog.Crawler` |
| `CoreHistoryCommands` | `CoreHistory` |

## Code words matching the screen (2026-12-20)

Names inside the code that used old words now use the screen words: Frame became Box, Reroute became Junction, Inspector became Details section, AutoRatio became Balance. Saved keys and lang keys did not change. `Port` stayed. A branch made before this can run `node dev/rename-words.mjs` to catch up. Also `CoreSolver.EPS` moved to `CoreUtil.Numbers.EPS`.

| Old | New |
|---|---|
| `AddFrames` | `AddBoxes` |
| `ModifyFrame` | `ModifyBox` |
| `RemoveFrames` | `RemoveBoxes` |
| `ResizeFrame` | `ResizeBox` |
| `FrameAction` | `BoxAction` |
| `STEP_8_GROUP_FRAME` | `STEP_8_GROUP_BOX` |
| `activeEditingFrameId` | `activeEditingBoxId` |
| `addFrame` | `addBox` |
| `addGroupFrame` | `addGroupBox` |
| `applyFrameDrag` | `applyBoxDrag` |
| `applyFrameResize` | `applyBoxResize` |
| `autoFitFrame` | `autoFitBox` |
| `autoRatioFrame` | `balanceBox` |
| `cFrame` | `cBox` |
| `candidateFrames` | `candidateBoxes` |
| `captureFramePositions` | `captureBoxPositions` |
| `capturedFrames` | `capturedBoxes` |
| `clearFrames` | `clearBoxes` |
| `collapseFrameIntoModule` | `collapseBoxIntoModule` |
| `collectCapturedFramesFromCandidates` | `collectCapturedBoxesFromCandidates` |
| `compoundFrame` | `compoundBox` |
| `createFrameAt` | `createBoxAt` |
| `createFrameFromSelection` | `createBoxFromSelection` |
| `deleteFrame` | `deleteBox` |
| `draggingFrame` | `draggingBox` |
| `executeFrameAction` | `executeBoxAction` |
| `expandedFrames` | `expandedBoxes` |
| `findCandidateFrames` | `findCandidateBoxes` |
| `findCompoundFrame` | `findCompoundBox` |
| `findFrameById` | `findBoxById` |
| `findFrameEnclosingNode` | `findBoxEnclosingNode` |
| `findTargetFrame` | `findTargetBox` |
| `findTightestFrame` | `findTightestBox` |
| `frameAtScreenCenter` | `boxAtScreenCenter` |
| `frameDeltas` | `boxDeltas` |
| `frameEditDialog` | `boxEditDialog` |
| `frameId` | `boxId` |
| `frameIds` | `boxIds` |
| `frameList` | `boxList` |
| `frameNodes` | `boxNodes` |
| `getFrames` | `getBoxes` |
| `handleBundleConnectToFrame` | `handleBundleConnectToBox` |
| `handleFrameHeaderClick` | `handleBoxHeaderClick` |
| `isCompoundFrame` | `isCompoundBox` |
| `isFrameCollapseButtonGlowing` | `isBoxCollapseButtonGlowing` |
| `isFrameSelected` | `isBoxSelected` |
| `isFrameStrictlyInside` | `isBoxStrictlyInside` |
| `lastClickedFrame` | `lastClickedBox` |
| `lastFrameHeaderClickTime` | `lastBoxHeaderClickTime` |
| `newFrame` | `newBox` |
| `newFrames` | `newBoxes` |
| `onFrame` | `onBox` |
| `onGroupFramed` | `onBoxCreated` |
| `openForFrame` | `openForBox` |
| `openFrameEditDialog` | `openBoxEditDialog` |
| `origFrameH` | `origBoxH` |
| `origFrameW` | `origBoxW` |
| `origFrameX` | `origBoxX` |
| `origFrameY` | `origBoxY` |
| `origFrameHeight` | `origBoxHeight` |
| `origFrameWidth` | `origBoxWidth` |
| `primaryFrame` | `primaryBox` |
| `removeFrame` | `removeBox` |
| `removedFrames` | `removedBoxes` |
| `renderFrameTooltips` | `renderBoxTooltips` |
| `renderFrames` | `renderBoxes` |
| `renderSingleFrame` | `renderSingleBox` |
| `renderSingleFrameTooltip` | `renderSingleBoxTooltip` |
| `resizeFrameDir` | `resizeBoxDir` |
| `resizeFrameStartX` | `resizeBoxStartX` |
| `resizeFrameStartY` | `resizeBoxStartY` |
| `resizingFrame` | `resizingBox` |
| `selFrames` | `selBoxes` |
| `selectFrame` | `selectBox` |
| `selectedFrameIds` | `selectedBoxIds` |
| `startFrameResize` | `startBoxResize` |
| `subFrames` | `subBoxes` |
| `takeFrames` | `takeBoxes` |
| `targetFrame` | `targetBox` |
| `tightestFrame` | `tightestBox` |
| `toggleFrame` | `toggleBox` |
| `transferFramesAndNotes` | `transferBoxesAndNotes` |
| `renderCardFrame` | `renderCardBorder` |
| `REROUTE_SIZE` | `JUNCTION_SIZE` |
| `Reroute` | `JunctionTip` |
| `Reroutes` | `Junctions` |
| `addRerouteNodeAt` | `addJunctionAt` |
| `appendRerouteFlowRates` | `appendJunctionFlowRates` |
| `appendRerouteTargetBatch` | `appendJunctionTargetBatch` |
| `bindRerouteIngredient` | `bindJunctionIngredient` |
| `bindRerouteStacks` | `bindJunctionStacks` |
| `computeRerouteLayout` | `computeJunctionLayout` |
| `createReroute` | `createJunction` |
| `feedingReroute` | `feedingJunction` |
| `findFeedingRerouteNode` | `findFeedingJunction` |
| `fromFeedsReroute` | `fromFeedsJunction` |
| `getRerouteIngredient` | `getJunctionIngredient` |
| `handleRerouteClick` | `handleJunctionClick` |
| `isOutputFeedingReroute` | `isOutputFeedingJunction` |
| `isReroute` | `isJunctionNode` |
| `renderRerouteNode` | `renderJunction` |
| `renderRerouteTooltip` | `renderJunctionTooltip` |
| `setReroute` | `setJunction` |
| `unbindRerouteIngredient` | `unbindJunctionIngredient` |
| `SubInspector` | `Section` |
| `nodeInspectorPanel` | `detailsPanel` |
| `pageSettingsInspector` | `pageSettingsSection` |
| `machineInspector` | `machineSection` |
| `junctionInspector` | `junctionSection` |
| `getActiveInspector` | `getActiveSection` |
| `unbindAllSubInspectors` | `unbindAllSections` |
| `onNodeInspectorOpened` | `onDetailsOpened` |
| `onNodeInspectorClosed` | `onDetailsClosed` |
| `inspectorTiers` | `detailsTiers` |
| `AUTO_RATIO` | `BALANCE` |
| `MAX_AUTO_RATIO_MACHINE_COUNT` | `MAX_BALANCE_COUNT` |
| `AutoRatioBottleneckTest` | `BalanceBottleneckTest` |
| `FractionalAutoRatioTest` | `FractionalBalanceTest` |
| `autoRatioFractionalDefault` | `balanceFractionalDefault` |
| `autoRatioFromAnchor` | `balanceFromAnchor` |
| `autoRatioHarmonized` | `balanceHarmonized` |
| `executeGroupAutoRatio` | `balanceGroup` |
| `isAutoRatioFractionalDefault` | `isBalanceFractionalDefault` |
| `setAutoRatioFractionalDefault` | `setBalanceFractionalDefault` |
| `onAutoRatioTriggered` | `onBalanceTriggered` |
| `performAutoRatio` | `performBalance` |
| `performDefaultAutoRatio` | `performDefaultBalance` |
| `quickAddWireShiftAutoRatio` | `quickAddWireShiftBalance` |
| `shiftAutoRatio` | `shiftBalance` |
| `testAutoRatioFromAnchorNode` | `testBalanceFromAnchorNode` |
| `testAutoRatioResolvesChanceAndUpstreamBottlenecks` | `testBalanceResolvesChanceAndUpstreamBottlenecks` |
| `testBidirectionalAutoRatioFromMiddleAnchor` | `testBidirectionalBalanceFromMiddleAnchor` |
| `testComplexCascadeWithSharedRawMaterialAutoRatio` | `testComplexCascadeWithSharedRawMaterialBalance` |
| `testDownstreamMachineCountGreaterThanOneCeilsInIntegerAutoRatio` | `testDownstreamMachineCountGreaterThanOneCeilsInIntegerBalance` |
| `testFractionalAutoRatioExactDecimals` | `testFractionalBalanceExactDecimals` |
| `frame` | `box` |
| `frames` | `boxes` |
| `reroute` | `junction` |
| `ClientRenderTooltips.Reroute` | `ClientRenderTooltips.JunctionTip` |
| `frame` / `frames` (a Box) | `box` / `boxes` |
| `reroute` (a junction node) | `junction` |

## Shorter names (2026-12-21)

What was inside the objects `CoreModelTypes` and `CoreUtil` is at the top level of the package `core` now, in the same files: `CoreModelTypes.Voltage` is `Voltage`, `CoreUtil.Reflect` is `Reflect`, `CoreUtil.Numbers.EPS` is `EPS`. Older tables above still say `CoreModelTypes.X`.

| Before | Now |
|---|---|
| `text("gui.gtcalcboard.x")`, `ClientDialog.tr("x")` | `tr("x")` |
| `Component.translatable("gui.gtcalcboard.x")` | `label("x")` |
| `ClientGui.font`, `k.font`, `font: Font` parameters | `font` |
| `graph.cachedPortStats(node, side, i)` | `graph.portStats(node, side, i)` |
| `ClientRenderTooltips.NodeControls`, `NodePort`, `QuickAdd`, `JunctionTip` and the board part of `Board` | `ClientRenderTooltips.Hover` |
| `ClientDialogMachineViews.ThreadingHelix` | `ClientDialogMachineViews.HelixView` |
| `CompatGregtechMachines.Overclock` | `CompatGregtechMachines.NativeOverclock` |
| `CompatGregtech.Ports`, `CompatStarTech.Ports` | `ProjectedPorts` in the same classes |
| `ClientGuiLayout.Bounds.RectBounds` | `Box` (in `ClientGui.kt`); the part box of `ClientDialogAddons` is `PartBox` |
| `ClientGui.PortRef`, `CoreModelGraph.PortKey` | `PortKey` (in `CoreModelGraph.kt`) |
| `ClientSearchDialog.ContextualWireTarget`, `QuickAdd.quickAddWire...` | `OpenWire` (in `ClientGuiWires.kt`), `QuickAdd.wire` |
| the card drawing functions of `ClientRenderCard` | `ClientRenderCard.Painter` |
| `ClientSearchPreview.calculatePreviewBounds`, `renderEmiPreviewDirect`... | `ClientSearchPreview.beside` / `ofEmi`, which give a `Card` |
| `ClientGuiActions.missingRate` | `graph.missingRate(port)` |

## The mod is Gregsheet (2026-12-21)

Everything above was written before this, so read its paths and ids with these names.

| Before | Now |
|---|---|
| mod id `gtcalcboard`, lang keys `gui.gtcalcboard.x`, `assets/gtcalcboard`, `/gtcalcboard` | `gregsheet`, `gui.gregsheet.x`, `assets/gregsheet`, `/gregsheet` |
| package `com.gtceu.calcboard`, folder `com/gtceu/calcboard` | `com.gregsheet`, `com/gregsheet` |
| `CalcBoardMod` | `GregsheetMod` |
| `calcboard_notes` (our guide pages) | `gregsheet_notes` |
| `gtcalcboard/calcboard_save.nbt`, `calcboard_cache` in the game folder | `gregsheet/gregsheet_save.nbt`, `gregsheet_cache` |
| resource pack `Calcboard live text` | `Gregsheet live text` |
| log prefix `[GTCalcBoard]` | `[Gregsheet]` |
