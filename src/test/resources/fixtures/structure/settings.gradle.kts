// Fixture for the structure adapter (StructureAdapterTest): two Java projects, :app depends on :core.
// core.AppOnly is used only by :app, so it is the class a structure run should want to move.
rootProject.name = "structure"
include(":core", ":app")
