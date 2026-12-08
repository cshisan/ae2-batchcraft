---
navigation:
  parent: index.md
  title: Transfer Unit Port
  icon: pp2mp_unit_port_transfer
  position: 60
item_ids:
- ae2_batchcraft:pp2mp_unit_port_transfer
---

# Transfer Unit Port

<ItemImage id="ae2_batchcraft:pp2mp_unit_port_transfer" scale="3" />

Sends ingredients using the Normal output method into an adjacent machine's inventory or tank.

&#160;

## Usage

- **Connect the machine:** [Bind a unit manager](manager.md), then point the port at a machine face that allows
  insertion.
- **Filters and priority:** Mark allowed materials. Open Priority from the left toolbar to set the allocation order;
  higher values are tried first.
- **Feeding mode:** Supports Normal, Slot Exclusive, Single Item and Same Type; see the [unit manager](manager.md).
  Configure centrally, or disable port synchronization for local settings.
- **Input precheck:** Disable synchronization to toggle it from the left toolbar. Enabled precheck requires room for all
  materials assigned to this port; disabling it allows the job to wait for space.
  See [Common Settings](../configuration.md).

&#160;

## Notes

- **Distinct resources:** In Same Type mode, cobblestone and oak logs cannot share a port within one job. The same
  resource may use that port from multiple ingredient slots.
- **Destination capacity:** The machine's insertion restrictions still apply. Feeding modes do not bypass capacity or
  resource limits.
- **Product returns:** This port only delivers materials. Add Return, Extraction or other product retrieval ports.
