<script lang="ts">
  import { invoke } from "@tauri-apps/api/core";

  const screens = [
    { name: "Diary", phase: 4, about: "Your meetings and journal, day by day." },
    { name: "To-Do", phase: 4, about: "Action items you can tick off." },
    { name: "Live", phase: 3, about: "The transcript while you record." },
    { name: "Search", phase: 4, about: "Search transcripts, notes, journal and to-dos." },
    { name: "Settings", phase: 3, about: "Engine, device, language and storage." },
  ];

  let current = $state(screens[0]);
  let version = $state("");

  // Outside Tauri (plain `npm run dev` in a browser) there is no backend.
  invoke<string>("app_version")
    .then((v) => (version = v))
    .catch(() => (version = "browser preview"));
</script>

<div class="shell">
  <nav aria-label="Screens">
    <h1>Lekha</h1>
    {#each screens as screen (screen.name)}
      <button
        aria-current={screen === current ? "page" : undefined}
        onclick={() => (current = screen)}
      >
        {screen.name}
      </button>
    {/each}
    <small>{version}</small>
  </nav>
  <main>
    <h2>{current.name}</h2>
    <p>{current.about}</p>
    <p class="muted">Not built yet. Planned for Phase {current.phase}.</p>
  </main>
</div>

<style>
  :global(:root) {
    color-scheme: light dark;
    font-family: "Segoe UI", system-ui, sans-serif;
  }
  :global(body) {
    margin: 0;
    background: Canvas;
    color: CanvasText;
  }
  .shell {
    display: grid;
    grid-template-columns: 12rem 1fr;
    min-height: 100vh;
  }
  nav {
    display: flex;
    flex-direction: column;
    gap: 0.25rem;
    padding: 1rem;
    border-right: 1px solid color-mix(in srgb, CanvasText 15%, transparent);
  }
  h1 {
    margin: 0 0 1rem;
    font-size: 1.25rem;
  }
  button {
    border: 0;
    border-radius: 0.4rem;
    padding: 0.5rem 0.75rem;
    background: transparent;
    color: inherit;
    font: inherit;
    text-align: left;
    cursor: pointer;
  }
  button:hover,
  button[aria-current="page"] {
    background: color-mix(in srgb, CanvasText 10%, transparent);
  }
  small,
  .muted {
    opacity: 0.6;
  }
  small {
    margin-top: auto;
  }
  main {
    padding: 1.5rem 2rem;
  }
</style>
