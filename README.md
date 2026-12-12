<p align="center">
  
  <img src="https://cdn.modrinth.com/data/cached_images/e56d5893ff8eb7106c2654f48e6f4901e6495008.png" alt="BobItem" width="400">
</p>

  
<p align="center">
  <a href="https://github.com/bilolib/BOBITEM">
    <img src="https://img.shields.io/badge/GitHub-Source-black?logo=github" alt="GitHub" />
  </a>
  <a href="https://github.com/bilolib/BOBITEM/blob/main/LICENSE">
    <img src="https://img.shields.io/badge/License-MIT-blue?logo=opensourceinitiative" alt="MIT License" />
  </a>
  <img src="https://img.shields.io/badge/Java-25-orange" alt="Java 25" />
  <a href="https://papermc.io/">
    <img src="https://img.shields.io/badge/Platform-Paper-blue" alt="Paper" />
  </a>
</p>

<p align="center">
  <strong>Create. Customize. Unleash Your Creativity.</strong>
</p>

<p align="center">
  Custom Items • Custom Blocks • Custom Armor • Custom Shields
</p>

<p align="center">
  Free • Automatic Resource Packs • No Client-Side Mods
</p>

<p align="center">
  <img src="https://cdn.modrinth.com/data/cached_images/6972256032ea357dcc0fe20216f5a5592f7454d9.png" alt="Ruby" width="128" style="image-rendering: pixelated;">
  &nbsp;&nbsp;&nbsp;
  <img src="https://cdn.modrinth.com/data/cached_images/d3ce735475d821915f507b3d3d8acc663e101ff7.png" alt="Pickaxe" width="128" style="image-rendering: pixelated;">
  &nbsp;&nbsp;&nbsp;
  <img src="https://cdn.modrinth.com/data/cached_images/a2dc7d90a74be59f6aae1b4fe9218f4f8fe1389c_0.webp" alt="Warden" width="128" style="image-rendering: pixelated;">
  &nbsp;&nbsp;&nbsp;
  <img src="https://cdn.modrinth.com/data/cached_images/7b4de63b1d46ce4e46fe7a13ced59fed162ad006.png" alt="Shield" width="128" style="image-rendering: pixelated;">
</p>

## 🌟 What is BobItem?

**BobItem** is a custom content engine for Paper servers that allows you to bring your own textures and 3D models into Minecraft without requiring client-side mods.

Create unique weapons, tools, decorative blocks, ores, armor and shields while keeping the familiar vanilla Minecraft experience.

Forget manually creating and distributing resource packs. BobItem handles resource pack generation, hosting and player distribution automatically.

Designed for Survival, SMP, RPG and creative servers, BobItem gives you the freedom to build your own content without forcing you into a predefined gameplay system.

**Your textures. Your models. Your server.**



<details>
<summary>📸 Screenshots & Showcase</summary>

![Custom Content Showcase](https://cdn.modrinth.com/data/cached_images/4047ba65e3c10cf00e2b43db756880c1924a4083.png)

![Custom Items](https://cdn.modrinth.com/data/cached_images/cb2ed0e3f6982a324831985688845ead38639e16_0.webp)

![Custom Equipment](https://cdn.modrinth.com/data/cached_images/680ffb7ff2a96a493e9fe02d835d5a878e63d385_0.webp)

![Gameplay Showcase](https://cdn.modrinth.com/data/cached_images/eeb33870514097f7abde85dd7ba20e5c388443d8_0.webp)

</details>

---

## ✨ Features

### ⚔️ Custom Items

- Custom 2D PNG textures
- Blockbench 3D model support
- Multiple textures per 3D model
- Animated texture support
- Automatic PNG detection and item registration
- Custom display names and lore
- Enchantment glow support
- Unbreakable item support
- Configurable vanilla base materials
- Persistent custom item identification
- Configurable crafting and anvil protection

### 🧱 Custom Blocks

- Fully placeable custom blocks
- 2D textures and custom 3D block models
- Configurable block hardness
- Required tools and minimum mining tiers
- Efficiency and Haste support
- Custom item and block drops
- Fortune and Silk Touch support
- Configurable experience rewards
- Explosion protection and TNT drop settings
- Piston protection
- Configurable placement rules
- Custom block sounds using Minecraft sound IDs
- Persistent SQLite block storage

### 💎 Custom Ore Generation

Create your own naturally generated ores and expand your server's survival experience.

- Configurable world selection
- Biome restrictions
- Minimum and maximum generation height
- Configurable vein sizes
- Generation chance
- Veins per chunk
- Replaceable block selection
- Air exposure restrictions

Ore generation is optional and applies to newly populated chunks.

### 🛡️ Custom Armor & Shields

- Custom armor inventory textures
- Custom worn armor textures
- Helmet, chestplate, leggings and boots support
- Modern Minecraft equipment assets
- Custom 2D and 3D shields
- Separate shield blocking models
- Multiple shield textures
- Configurable model display transforms
- Vanilla armor and shield mechanics

Create unique equipment without replacing the appearance of ordinary vanilla items.

### 🌐 Automatic Resource Packs

- Automatic resource pack generation
- Built-in HTTP resource pack hosting
- Automatic player distribution
- Live asset change detection
- Automatic resource pack rebuilding
- SHA-1 based resource pack versioning
- Background resource pack rebuilding
- Previous active pack retained when a new build fails
- Shared resource pack for items, blocks and equipment

No client-side mods or manual resource pack installation are required when automatic hosting is configured correctly.

---

## 📦 Installation

1. Download `bobitem.jar`.
2. Place it inside your server's `plugins/` folder.
3. Start your server.
4. Configure the generated `config.yml`.
5. Add your custom textures and models.
6. Start creating!

BobBlock is already integrated into BobItem. A separate BobBlock plugin is not required.

### Updating from an older version

Back up your world and the entire `plugins/bobitem/` folder before updating.

Stop your server, replace the old JAR and start your server again.

Known legacy asset paths are automatically migrated to the new folder structure. Existing configuration files are preserved.

Do not delete your saved block database or slot allocation files.

---

## 📁 Organized File Structure

BobItem automatically creates an organized folder structure for your custom content.

```
plugins/bobitem/
├── config.yml
├── items.yml
├── blocks.yml
│
├── assets/
│   ├── textures/
│   │   ├── items/
│   │   ├── blocks/
│   │   └── armor/
│   │
│   └── models/
│       ├── items/
│       └── blocks/
│
├── data/
│   ├── backups/
│   ├── ore-journal/
│   ├── slots.properties
│   └── placed-blocks.db
│
└── resourcepack/
    ├── generated-resourcepack/
    └── bobitem-resourcepack.zip
```

| Folder | Purpose |
| --- | --- |
| `assets/textures/items/` | Custom item PNG textures |
| `assets/textures/blocks/` | Custom block PNG textures |
| `assets/textures/armor/` | Worn armor textures |
| `assets/models/items/` | Custom item and shield JSON models |
| `assets/models/blocks/` | Custom block JSON models |
| `data/` | Persistent block data and backups |
| `resourcepack/` | Automatically generated resource pack |

---

## 🎨 Creating Custom Content

<details>
<summary>⚔️ Creating a 2D Item</summary>

Place your PNG texture inside:

`plugins/bobitem/assets/textures/items/`

For example:

`ruby_sword.png`

BobItem can automatically detect and register the new texture.

To customize the item, add its definition to `items.yml`:

```yaml
items:
  ruby_sword:
    type: 2d
    material: DIAMOND_SWORD
    texture: ruby_sword.png
    display-name: "&cRuby Sword"
    lore:
      - "&7A custom ruby sword."
    unbreakable: false
    glow: false
```

Give yourself the item:

```
/bobitem give YourName ruby_sword 1
```

</details>

<details>
<summary>🔨 Creating a 3D Item</summary>

Create or import a Java item model using Blockbench.

Place your PNG textures inside:

`plugins/bobitem/assets/textures/items/`

Place your JSON models inside:

`plugins/bobitem/assets/models/items/`

Example configuration:

```yaml
items:
  bob_mace:
    type: 3d
    material: MACE
    texture: mace.png
    model: bob_mace.json
    display-name: "&6Bob Mace"
    lore:
      - "&7A custom 3D weapon."
      - "&ePowered by BobItem."
    unbreakable: true
    glow: false
```

Give yourself the item:

```
/bobitem give YourName bob_mace 1
```

</details>

<details>
<summary>🧱 Creating a Custom Block</summary>

Place your PNG texture inside:

`plugins/bobitem/assets/textures/blocks/`

Configure your custom block in `blocks.yml`:

```yaml
blocks:
  ruby_block:
    enabled: true
    name: "&cRuby Block"
    texture: ruby_block.png

    properties:
      hardness: 3.0
      unbreakable: false
      blast-protected: true

    mining:
      tool: PICKAXE
      minimum-tier: IRON
      requires-correct-tool: true
      efficiency: true
      haste: true

    drops:
      - item: self
        min-amount: 1
        max-amount: 1
        chance: 100.0
        fortune: false

    silk-touch:
      enabled: true
      drop-self: true

    experience:
      min: 0
      max: 0
```

Give yourself the block:

```
/bobblock give YourName ruby_block 1
```

Custom 3D blocks are also supported through JSON models stored in `assets/models/blocks/`.

</details>

<details>
<summary>💎 Creating a Custom Ore</summary>

Add the following settings to your custom block definition:

```yaml
world-generation:
  enabled: true
  worlds: [world]
  min-y: -64
  max-y: 16
  veins-per-chunk: 3
  min-vein-size: 2
  max-vein-size: 6
  chance: 35.0
  discard-on-air-exposure: 0.5
  replace: [STONE, DEEPSLATE]
  biomes: [ALL]
```

Your custom block can now generate naturally in newly populated chunks using the configured generation rules.

</details>

<details>
<summary>🛡️ Creating Custom Armor</summary>

Custom armor uses two types of textures:

- Inventory item texture
- Worn armor layer texture

Place inventory textures inside:

`plugins/bobitem/assets/textures/items/`

Place armor layer textures inside:

`plugins/bobitem/assets/textures/armor/`

Example configuration:

```yaml
items:
  warden_chestplate:
    type: 2d
    material: DIAMOND_CHESTPLATE
    texture: warden_chestplate.png
    armor-texture: warden_layer_1.png
    display-name: "&bWarden Chestplate"
```

Supported armor parts:

- Helmet
- Chestplate
- Leggings
- Boots

Use a standard Minecraft armor UV layout of 64x32 pixels or an integer multiple of that resolution.

Helmets, chestplates and boots use Layer 1 textures. Leggings use Layer 2 textures.

Custom armor textures retain vanilla armor geometry and mechanics.

</details>

<details>
<summary>🛡️ Creating a Custom Shield</summary>

BobItem supports both 2D and 3D shield models.

### 2D Shield

```yaml
items:
  my_shield:
    type: 2d
    material: SHIELD
    texture: my_shield.png
    display-name: "&6My Shield"
```

### 3D Shield

```yaml
items:
  my_shield:
    type: 3d
    material: SHIELD
    texture: my_shield.png
    model: my_shield.json
    shield-blocking-model: my_shield_blocking.json
    display-name: "&6My Shield"
```

The optional `shield-blocking-model` allows a separate appearance while the player is blocking.

Normal and blocking model transforms can be configured in Blockbench.

Shields retain their vanilla blocking mechanics.

</details>

---

## ⚔️ Commands & Permissions

### Item Commands

| Command | Description |
| --- | --- |
| `/bobitem give <player> <item> [amount]` | Give a custom item |
| `/bobitem list` | List registered custom items |
| `/bobitem reload` | Reload content and rebuild the resource pack |

### Block Commands

| Command | Description |
| --- | --- |
| `/bobblock give <player> <block> [amount]` | Give a custom block |
| `/bobblock list` | List registered custom blocks |
| `/bobblock reload` | Reload content and settings |
| `/bobblock pack` | Rebuild the shared resource pack |
| `/bobblock ore` | Access ore-related commands |
| `/bobblock audit` | Inspect tracked blocks in the current chunk |
| `/bobblock status` | View block storage status |
| `/bobblock backup` | Request a database backup |

### Permissions

| Permission | Description |
| --- | --- |
| `bobitem.admin` | Administrative item commands |
| `bobblock.admin` | Administrative block commands |

Both permissions are granted to server operators by default.

---

## ⚙️ Configuration Guide

<details>
<summary>📋 Default Configuration</summary>

Location:

`plugins/bobitem/config.yml`

```yaml
resource-pack:
  namespace: bobitem
  output-zip: bobitem-resourcepack.zip
  description: "BobItem generated pack"
  hosting:
    enabled: true
    bind-address: "0.0.0.0"
    port: 8080
    public-url: "http://127.0.0.1:8080"
  required: true
  prompt: "Install the resource pack to see custom items and blocks."

auto-items:
  enabled: true
  material: PAPER
  watch: true
  scan-ticks: 20

auto-blocks:
  enabled: true
  watch: true

block-engine:
  extended-slots: false
  mining-debug: false
  native-placement-bridge: true
  cache-chunks: 256
  durable-writes: false

explosion:
  tnt-drops: true

item-interactions:
  protect-crafting: true
  protect-anvil: true
```

### Resource Pack Settings

| Setting | Description |
| --- | --- |
| `namespace` | Namespace used for custom item assets |
| `output-zip` | Generated resource pack filename |
| `description` | Resource pack description |
| `required` | Requires players to accept the pack |
| `prompt` | Resource pack prompt displayed to players |

Changing the namespace may require existing custom items to be recreated.

### Automatic Registration

BobItem can automatically register new PNG textures as items or blocks.

| Setting | Description |
| --- | --- |
| `auto-items.enabled` | Enable automatic item registration |
| `auto-items.material` | Default material for automatic items |
| `auto-items.watch` | Detect item asset changes |
| `auto-items.scan-ticks` | File scanning interval |
| `auto-blocks.enabled` | Enable automatic block registration |
| `auto-blocks.watch` | Detect block asset changes |

Use lowercase letters, numbers, underscores or hyphens for asset filenames.

### Applying Changes

After editing your configuration, execute:

```
/bobitem reload
```

Check the server console for resource pack build completion.

Some storage settings require a server restart.

</details>

<details>
<summary>🌐 Resource Pack Hosting Setup</summary>

BobItem includes a built-in HTTP server for resource pack distribution.

### Local Testing

```yaml
resource-pack:
  hosting:
    enabled: true
    bind-address: "0.0.0.0"
    port: 8080
    public-url: "http://127.0.0.1:8080"
```

### Public Server

```yaml
resource-pack:
  hosting:
    enabled: true
    bind-address: "0.0.0.0"
    port: 8080
    public-url: "http://YOUR_SERVER_IP:8080"
```

Make sure the configured TCP port is accessible to your players.

If you use a Minecraft hosting provider, an additional port allocation may be required.

**Important:** Remote players cannot download resource packs from `localhost` or `127.0.0.1`.

### Manual Resource Pack Distribution

If you prefer external hosting or manual distribution, built-in hosting can be disabled.

The generated resource pack is located at:

`plugins/bobitem/resourcepack/bobitem-resourcepack.zip`

</details>

---

## 🧩 Developer API

BobItem provides a Content API for addon and plugin developers.

- Access registered custom content
- List available textures and models
- Manage item and block definitions
- Validate and save content configurations
- Request content reloads
- Extend BobItem through separate addons

BobItemGUI is built using this API.

BobItem focuses on custom content and appearance, allowing developers and server owners to build additional gameplay systems around it.

---

## 📋 Requirements

| Requirement | Version |
| --- | --- |
| Minecraft | 26.3 |
| Server Software | Paper |
| Java | 25 |
| Client-Side Mods | Not required |
| External Resource Pack Hosting | Optional |
| BobItemGUI | Optional |

---

## ⚠️ Important Information

BobItem is currently under active development.

- Custom blocks use reserved vanilla Note Block states.
- The default block allocation supports 24 custom block IDs.
- Extended mode supports up to 168 allocated block IDs.
- Custom block collision boxes remain full cubes.
- Resource packs or plugins that modify the same Note Block states may conflict.
- Custom worn armor uses vanilla armor geometry.
- Custom shield models do not automatically display vanilla banner patterns.
- Always back up your server before updating.
- Do not delete persistent block data or slot allocation files.

Please test new versions on a development server before using them in production.

---

## 💙 Why BobItem?

BobItem is designed to give server owners creative freedom without unnecessary gameplay complexity.

- No forced RPG systems
- No mandatory ability systems
- No client-side mods
- No manual resource pack setup for players when automatic hosting is configured
- Organized asset management
- Optional in-game graphical editor
- Free for personal and commercial Minecraft servers

Focus on creating your content and let BobItem handle the resource pack infrastructure.
