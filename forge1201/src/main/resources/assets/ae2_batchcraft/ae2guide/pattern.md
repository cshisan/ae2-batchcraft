---
navigation:
  parent: index.md
  title: PP2MP Pattern
  icon: pp2mp_pattern
  position: 160
item_ids:
  - ae2_batchcraft:pp2mp_pattern
---

# PP2MP Pattern

<ItemImage id="ae2_batchcraft:pp2mp_pattern" scale="3" />

A processing pattern with ingredient output methods, directions and batch quantities. It also supports a real output
marker for fake crafting.

&#160;

## Usage

- **Encode a recipe:** Right-click air to open the editor, or right-click a connected AE block to also access network
  storage. Set ingredients and products, then click Encode.
- **Ingredient settings:** `Ctrl-middle-click` an input slot to select Normal, Drop, Place or Fake Crafting, and an
  output direction where applicable.
- **Batch settings:** `Ctrl-middle-click` the first product to set the [batch count](batch.md), then select batch
  distribution on the input.
- **Real output:** A marker slot appears above Encode when a nonempty ingredient uses Fake Crafting.
  See [Fake Crafting Converter](fake_crafting_converter.md) for setup and completion rules.
- **View crafting jobs:** When opened on an AE network, the terminal's top-right crafting button opens the job view.

&#160;

## Editing Drafts

- **Resume editing:** Closing the screen or opening a crafting screen preserves unencoded ingredients, products, output
  settings, batch count and the real output marker. Reopen the pattern to continue.
- **Apply the recipe:** A recipe becomes usable for crafting only after Encode succeeds. Editing an encoded pattern
  without successfully encoding it leaves the provider using its previous recipe.
- **Encode a stack:** Open a stack of blank patterns directly. Each successful encoding produces one pattern; the
  remaining blanks keep the draft for repeated encoding.
- **Separate drafts:** Each stack keeps its own draft, even when moved to another inventory slot. Splitting a stack
  gives both stacks the same initial draft, which can then be edited independently.
- **Stack blanks again:** Blank patterns with different drafts cannot merge. Use the editor's Clear button to remove a
  blank pattern's draft before merging it with ordinary blanks.

&#160;

## Notes

- **Recipe type:** Only processing recipes are supported. Invalid ingredients, products or quantities produce an
  explanation instead of saving an invalid pattern.
- **Empty slots:** Gaps between ingredients also support Normal, Drop and Place, but not Fake Crafting. They do not
  replace ingredients and can reserve ports in [Slot Exclusive mode](unit/manager.md).
- **Directions and ports:** An ordinary output's direction selects a face of the same adjacent machine. Unit ports use
  their own facing. Drop and Place need their corresponding unit ports.
- **Clear encoding:** Shift-right-click an encoded pattern to clear its recipe and draft, restoring a blank PP2MP
  pattern. Encoded patterns do not stack.
- **Convert to AE2:** Craft one PP2MP pattern alone to obtain the corresponding blank or encoded AE2 pattern. The mod's
  additional settings are removed.
