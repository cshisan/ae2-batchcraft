---
navigation:
  parent: index.md
  title: Pattern P2MP Output
  icon: pp2mp_output
  position: 30
item_ids:
- ae2_batchcraft:pp2mp_output
---

# Pattern P2MP Output

<ItemImage id="ae2_batchcraft:pp2mp_output" scale="3" />

Connects one adjacent machine, delivers materials assigned by an input, and sends products back to the pattern provider.

&#160;

## Usage

- **Connect the machine:** Point the output at the machine, connect it to the input's AE network, and load the input's
  frequency with a memory card.
- **Input precheck:** Configure it on the General page. By default, the machine must accept all materials for the
  delivery. Disable it to accept the job first and deliver gradually as space becomes available;
  see [Common Settings](configuration.md).
- **Return products:** Receive products pushed by the machine, or enable product extraction to pull them.
  See [Common Settings](configuration.md) for the extraction options.
- **Continuous supply:** Use a [resource intake](resource_intake.md) to replenish the
  machine. [Supply filtering](provider_filter.md) controls allowed resources and target stock.
- **Synchronize settings:** Job settings can follow the input, and supply filters can follow the intake. Disable the
  relevant synchronization to configure them independently.

&#160;

## Notes

- **Machine faces:** The connected face must allow the required operation. A pattern's output direction selects a face
  of that same adjacent machine.
- **Jobs and supply:** Continuous supply needs no crafting job. Crafting product returns require an operational job.
- **Further deliveries:** [Blocking mode](configuration.md) controls whether another job can be accepted while waiting
  for products.
