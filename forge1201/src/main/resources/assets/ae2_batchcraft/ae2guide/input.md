---
navigation:
  parent: index.md
  title: Pattern P2MP Input
  icon: pp2mp_input
  position: 20
item_ids:
- ae2_batchcraft:pp2mp_input
---

# Pattern P2MP Input

<ItemImage id="ae2_batchcraft:pp2mp_input" scale="3" />

Receives processing jobs from an adjacent pattern provider and assigns them to outputs or unit managers on the same
frequency.

&#160;

## Usage

- **Connect the provider:** Point the provider at the input's front and bind endpoint frequencies as described
  in [Getting Started](getting_started.md).
- **Job allocation:** Round-robin, random and priority settings determine which available output or manager is tried
  first.
- **Delivery method:** Full dispatch delivers the whole recipe. [Batch distribution](batch.md) divides it into smaller
  batches according to the pattern.
- **Shared settings:** Synchronized outputs and managers can follow the input's settings to reduce repeated
  configuration.

&#160;

## Notes

- **Requirements:** The input needs power and a channel. Endpoints must share its AE network and frequency.
- **Accepting another job:** [Input precheck](configuration.md) determines whether to wait or accept and hold materials
  when the target cannot currently receive them. [Blocking mode](configuration.md) separately determines whether earlier
  products must return first.
- **Reset scope:** Resetting an input affects jobs on endpoints sharing its frequency. Read
  the [reset notes](configuration.md) before using it.
