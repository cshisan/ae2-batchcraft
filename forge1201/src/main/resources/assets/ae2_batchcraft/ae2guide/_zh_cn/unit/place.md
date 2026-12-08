---
navigation:
  parent: index.md
  title: 放置单元端口
  icon: pp2mp_unit_port_place
  position: 80
item_ids:
  - ae2_batchcraft:pp2mp_unit_port_place
---

# 放置单元端口

<ItemImage id="ae2_batchcraft:pp2mp_unit_port_place" scale="3" />

把分配到的方块或流体放在端口正前方，用于世界中的加工配方。

&#160;

## 使用

- **配置配方：** [绑定单元管理器](manager.md)，在 [PP2MP 样板](../pattern.md)中把对应材料的输出方式设为放置。
- **材料与模式：** 可用过滤限制放置材料，并选择四种[投料模式](manager.md)。关闭同步后可独立设置。
- **接单预检：**
  左侧按钮控制接单时是否检查当前能否放置；关闭后可先接单，等待目标位置可用。同步开启时跟随管理器，详见[公共配置](../configuration.md)。
- **优先级：** 点击左侧“优先级”按钮设置，数值越高越先尝试分配材料。

&#160;

## 特殊使用说明

- **放置位置：** 端口正面朝向目标位置，该位置必须允许放置所选材料。
- **普通物品：** 不能放置成方块的物品不适用；需要释放物品时使用[掉落端口](drop.md)。
- **产物获取：** 本端口只负责放置，需按配方另外安排破坏、收集或其他产物回收方式。
