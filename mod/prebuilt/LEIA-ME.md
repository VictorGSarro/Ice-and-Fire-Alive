# mod/prebuilt

Classes que só existem compiladas e entram no jar do jeito que estão (`build.gradle`, tarefa `jar`).

- `dev/iafvivo/client/MembraneLayer.class` e `MembraneLayer$Add.class`: a camada que desenha as membranas das asas
  (0.60.5 a 0.60.12), copiadas do jar 0.60.14. O código-fonte dela não foi encontrado. Ela só usa `dev.iafvivo.Safe`
  e se registra sozinha pelo evento `EntityRenderersEvent.AddLayers`.
