---
navigation:
  parent: index.md
  title: 掉落单元端口
  icon: pp2mp_unit_port_drop
  position: 70
item_ids:
  - ae2_batchcraft:pp2mp_unit_port_drop
---

# 掉落单元端口

<ItemImage id="ae2_batchcraft:pp2mp_unit_port_drop" scale="3" />

将材料释放到端口前方，适合需要把物品投入世界中的加工配方。

&#160;

## 使用

- **配置配方：** [绑定单元管理器](manager.md)，在 [PP2MP 样板](../pattern.md)中把对应材料的输出方式设为掉落。
- **材料与模式：** 可用端口过滤筛选材料，并选择管理器提供的四种[投料模式](manager.md)。关闭同步后可在端口独立设置。
- **接单预检：**
  左侧按钮控制接单时是否检查当前能否释放材料；关闭后可先接单等待。同步开启时跟随管理器，详见[公共配置](../configuration.md)。
- **优先级：** 点击左侧“优先级”按钮设置，数值越高越先尝试分配材料。

&#160;

## 特殊使用说明

- **目标空间：** 端口前方需要适合释放材料的空间，物品会成为掉落物。
- **其他资源：** 仅支持可在世界中放出的资源。能存入 AE 网络，不代表可以用本端口放出。
- **回收安排：** 本端口不收回产物，可另配[收集端口](collect.md)或其他回收设备。
