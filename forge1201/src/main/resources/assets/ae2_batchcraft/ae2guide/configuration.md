---
navigation:
  parent: index.md
  title: Common Settings
  position: 180
---

# Common Settings

Shared settings for inputs, outputs and unit managers, covering input precheck, product returns, further jobs,
synchronization and resets.

&#160;

## Return Modes

- **Strict: Full Match.** The resource and its additional data must match, including item names and enchantments.
- **Strict: Ignore NBT.** Items ignore custom NBT only. Names, enchantments and other properties must still match.
- **Strict: Registry ID Only.** Matches the registry ID within the same resource type, without comparing additional
  properties.
- **Unblocked.** Accepts undeclared resources during a job. Only resources that fully match a required product count
  toward completion.
- **Completion:** Ordinary jobs require every declared product in the required amount. Fake crafting uses
  the [real output marker](fake_crafting_converter.md). Extra quantities may return while a job is active. These
  settings do not change AE2's own crafting matching rules.

&#160;

## Blocking Mode

- **Enabled (default):** Waits for the current job to finish before accepting another. Applies to full dispatch and
  batch distribution.
- **Disabled:** Another job can start after all previous materials have been sent and admission checks pass, without
  waiting for earlier products. Unsent materials or materials awaiting return still require waiting.
- **Enabling again:** Existing jobs continue, and all must finish before another is accepted. Matching products complete
  earlier jobs first.
- **Different settings:** Unblocked return mode controls which resources may return. Job blocking mode controls when
  another job may start.
- **Redstone recipes:** Pulses from concurrent jobs may overlap. Keep blocking enabled when each job needs a separate
  trigger.

&#160;

## Input Precheck

- **Enabled (default):** Outputs and Transfer ports require enough capacity for all allocated materials. Placement and
  Drop ports must be able to deliver now, but may finish gradually.
- **Disabled:** Accepts a job and buffers its materials even when the target is temporarily full or the placement
  position is occupied. Delivery continues as space becomes available. No further job is accepted while materials remain
  unsent.
- **Where to configure:** Use the General page on inputs, outputs and managers, or the left toolbar on output-type unit
  ports. Synchronization copies the upstream setting; disable it to configure a device independently. Changes apply to
  future admissions.
- **Requirements remain:** Valid connections, the matching storage interface, port filters and feeding-mode limits still
  apply. Disabling precheck does not increase Single Item allowances or bypass Slot Exclusive and Same Type
  restrictions.
- **Caution:** Unsuitable materials or targets may leave a job waiting indefinitely. Correct the setup or reset the job.
  Special machines that accept recipes through AE2's crafting interface still decide whether to accept a recipe
  themselves.

&#160;

## Synchronization and Extraction

- **Follow settings:** Outputs and managers can follow the input's job settings.
  See [Supply Filtering](provider_filter.md) for filter synchronization. Synchronized settings are read-only; disabling
  synchronization retains their current values.
- **Read selected options:** Disabled option buttons still highlight the selected option's text during synchronization.
  Enabling synchronization again applies upstream settings rather than restoring earlier independent settings.
- **Where settings apply:** The product extraction switch controls ordinary outputs. Manager extraction settings apply
  to Extraction and Collection ports. Resource intakes have separate active acquisition settings.
- **Interval and amount:** The minimum extraction interval is `1 tick`. Amount is a per-cycle limit, subject to stock,
  machine restrictions and return capacity. See [Collection ports](unit/collect.md) for dropped-item quantities.
- **Resuming extraction:** Extraction may take a short time to resume after being idle or blocked.

&#160;

## Resetting Jobs

- **Reset scope:** Resetting an input cancels its waiting batches and resets endpoints on the same frequency. An output
  or manager resets only its own jobs.
- **Materials and crafting:** Unsent materials wait to be returned. Materials already inserted and blocks already placed
  or broken are not restored. Cancel AE2 CPU crafting jobs separately.
