# IntegApp 0.4.2 脚本

[English](SCRIPTS.md) · [格式 2 与原有指令](PACKAGE-FORMAT-ZH.md) · [调试器](DEBUGGING-ZH.md)

脚本是一组有名称的声明式指令数组，不执行 JavaScript。在布局根对象添加 `"scripts":"logic.json"`，再添加按钮 `{"type":"button","label":"求和","action":"script.run","script":"sum"}`。下面的 `logic.json` 需要布局中有 `items`、`count`、`i`、`item`、`total` 五个字段。它在本地计算三个数字的总和并保存结果 `10`。

```json
{
  "scripts": {
    "sum": [
      {"op":"json.get","value":"{\"values\":[2,3,5]}","key":"values","target":"items"},
      {"op":"array.length","value":{"field":"items"},"target":"count"},
      {"op":"field.set","value":"0","target":"i"},
      {"op":"field.set","value":"0","target":"total"},
      {"op":"loop.repeat","count":{"field":"count"},"steps":3},
      {"op":"array.get","value":{"field":"items"},"index":{"field":"i"},"target":"item"},
      {"op":"math.add","value":{"field":"total"},"other":{"field":"item"},"target":"total"},
      {"op":"math.add","value":{"field":"i"},"other":"1","target":"i"},
      {"op":"data.put","key":"sum","value":{"field":"total"}},
      {"op":"status","value":{"default":"Sum saved","zh":"合计已保存","zh-CN":"总和已保存"}}
    ]
  }
}
```

## 取值与限制

- `value`、`other`、`url`、`body`、`count` 和 `index` 接受字符串、包含 `default` 的本地化字符串映射，或仅含 `field` 的字段引用 `{"field":"id"}`。加载时按布局语言优先匹配具体语言标签，再匹配较通用的语言，最后回退到 `default`。所有译文都须通过校验。字段 ID、操作名等标识符不参与翻译。仅 `count`、`index` 还接受 JSON 整数字面量；文本形式须为 1–3 个 ASCII 数字。
- UTF-8 脚本文件最大 128 KiB，包含 1–48 个脚本，每个脚本 1–64 条源指令。每个字段或字面量上限为 8,192 个 UTF-16 单元，状态文本最多显示 400 个。新增 JSON 和 HTTPS 指令遇到超长结果会报错，不会截断。源字段和目标字段可以相同。
- 单次运行累计最多执行 1,024 条指令，包括重复执行的循环体。如果指令报错、提交前停止运行或脚本写入与并发存储变更冲突，本次待提交的本地修改会丢弃。普通运行与调试使用同样的快照和提交检查，等待网络时均不占用存储锁。已发往服务器的请求不会随本地事务回滚。

## 对象与数组

字段保存的是**文本**。可用 `"{}"` 初始化对象、`"[]"` 初始化数组。每条指令从 `value` 读取 JSON，向 `target` 写入文本。读取字符串时去掉外层引号，数字和布尔值返回文本，嵌套对象或数组返回 JSON，`null` 返回空文本。修改操作将 `other` 作为**字符串**自动转义后写入，不会将其解析为另一份 JSON。

| 操作 | 额外参数与结果 |
| --- | --- |
| `json.get` | 固定的 `key`（1–80 个 UTF-16 单元）；键不存在时返回空文本。 |
| `json.set` | `key`、`other`：新增或替换成员，返回修改后的对象。 |
| `json.keys` | 返回按键名排序的 JSON 数组。 |
| `array.length` | 返回元素数量。 |
| `array.get` | `index`：按从 0 开始的下标读取已有元素。 |
| `array.set` | `index`、`other`：替换已有元素，返回修改后的数组。 |
| `array.append` | `other`：追加一个字符串，返回修改后的数组。 |

JSON 需语法正确、键名唯一，最多嵌套 16 层，每个对象或数组最多 512 项。数字最多 128 个字符，十进制标度范围为 −128…128。容器类型错误、下标越界或 JSON 格式错误会终止脚本。

## 有限循环

`loop.repeat` 进入循环时读取一次 `count`（0–64），按该次数重复执行紧随其后的 `steps` 条源指令。`steps` 须是正的 JSON 整数且不能超过剩余指令数。次数为 0 时跳过循环体。不支持嵌套循环。条件分支可以跳过整个循环或本轮剩余指令，但不能跳入循环体或从循环体跳到循环之后的其他指令。调试器保留源指令行号并显示当前轮次。还有下一轮时，`break N` 也可指定同一循环体内的当前行或更早的行。

## HTTPS 请求

在清单声明 `"permissions":["https"]`，安装后在应用详情中开启权限。加载时检查权限声明；每次请求前及返回响应前检查当前授权，调试运行亦然。其他操作不需要此权限。以下示例可加入包含 `items`、`total` 字段的脚本，请用实际 API 替换示例地址：

```json
[
  {"op":"https.get","url":"https://example.org/items","target":"items"},
  {"op":"json.set","value":"{}","key":"sum","other":{"field":"total"},"target":"total"},
  {"op":"https.post","url":"https://example.org/results","body":{"field":"total"},"target":"total"}
]
```

每次运行最多发起 4 次请求，循环内也计数。URL 仅接受带主机名的 HTTPS 地址，最多 2,048 个 UTF-16 单元；禁止内嵌凭据、片段和重定向。GET 无请求体。POST 将 `body` 以 UTF-8 发送，`Content-Type: application/json; charset=utf-8`，正文最多 8 KiB；发送前自行构造 JSON。脚本不能自定义请求头。仅接受 2xx 响应，响应须为 UTF-8，且同时满足 32 KiB 和 8,192 个 UTF-16 单元的上限，无 `Content-Length` 时同样检查。连接与读取超时各为 5 秒，读取间还会检查累计耗时是否超过 12 秒。停止操作可能需要等待当前阻塞调用返回。
