package me.blzr.gda.jarfixture.model

class ItemTag(val name: String)
class ItemSpec(val tag: ItemTag)
class Money(val cents: Long)
class CreateItemRequest(val spec: ItemSpec, val price: Money)
class CreateItemResponse(val id: String)
class ListItemsRequest(val limit: Int)
class ListItemsResponse(val items: List<ItemSpec>)
class OrderNote(val text: String)
class CreateOrderRequest(val note: OrderNote, val total: Money)
class CreateOrderResponse(val id: String)
