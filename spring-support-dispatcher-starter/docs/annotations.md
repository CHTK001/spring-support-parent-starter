# 自定义注解说明

> 本文件由 `ops/gen-annotation-docs.ps1` 生成，列出本模块 `src/main/java` 下声明的自定义注解。
> 语义、默认值与约束以源码 javadoc 为准；修改注解后请重新生成。

| 注解 | 包 | Target | Retention | 说明 | 源码 |
| --- | --- | --- | --- | --- | --- |
| @DeadLetterListener | com.chua.starter.queue.annotation | @Target(ElementType.METHOD) | @Retention(RetentionPolicy.RUNTIME) | 死信队列监听注解 | src/main/java/com/chua/starter/queue/annotation/DeadLetterListener.java |
| @EnableMessageQueue | com.chua.starter.queue.annotation | @Target(ElementType.TYPE) | @Retention(RetentionPolicy.RUNTIME) | 启用消息队列功能 | src/main/java/com/chua/starter/queue/annotation/EnableMessageQueue.java |
| @EventToQueue | com.chua.starter.queue.annotation | @Target(ElementType.TYPE) | @Retention(RetentionPolicy.RUNTIME) | 事件转队列注解 | src/main/java/com/chua/starter/queue/annotation/EventToQueue.java |
| @QueueEventListener | com.chua.starter.queue.annotation | @Target(ElementType.METHOD) | @Retention(RetentionPolicy.RUNTIME) | 队列事件监听注解 | src/main/java/com/chua/starter/queue/annotation/QueueEventListener.java |
| @QueueListener | com.chua.starter.queue.annotation | @Target(ElementType.METHOD) | @Retention(RetentionPolicy.RUNTIME) | 队列监听注解 | src/main/java/com/chua/starter/queue/annotation/QueueListener.java |
