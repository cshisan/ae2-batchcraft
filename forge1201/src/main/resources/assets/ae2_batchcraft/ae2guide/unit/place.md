---
navigation:
  parent: index.md
  title: Placement Unit Port
  icon: pp2mp_unit_port_place
  position: 80
item_ids:
- ae2_batchcraft:pp2mp_unit_port_place
---

# Placement Unit Port

<ItemImage id="ae2_batchcraft:pp2mp_unit_port_place" scale="3" />

Places assigned blocks or fluids directly ahead for recipes performed in the world.

&#160;

## Usage

- **Prepare the recipe:** [Bind a unit manager](manager.md) and set the ingredient's output method to Place in
  the [PP2MP pattern](../pattern.md).
- **Materials and mode:** Filter the allowed materials and choose from the four [feeding modes](manager.md). Disable
  synchronization for independent settings.
- **Input precheck:** The left toolbar controls whether placement must be possible when accepting a job. Disable it to
  accept first and wait for the position to become available. Synchronized ports follow their manager;
  see [Common Settings](../configuration.md).
- **Priority:** Open Priority from the left toolbar. Higher values are tried first when assigning materials.

&#160;

## Notes

- **Placement position:** Point the port at the target position, which must allow the chosen material to be placed.
- **Ordinary items:** Items that cannot be placed as blocks are unsuitable. Use a [Drop port](drop.md) to release them.
- **Retrieve products:** This port only places materials. Arrange breaking, collection or another product retrieval
  method for the recipe.
