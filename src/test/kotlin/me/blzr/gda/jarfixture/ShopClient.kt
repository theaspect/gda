package me.blzr.gda.jarfixture

import me.blzr.gda.jarfixture.model.CreateItemRequest
import me.blzr.gda.jarfixture.model.CreateItemResponse
import me.blzr.gda.jarfixture.model.CreateOrderRequest
import me.blzr.gda.jarfixture.model.CreateOrderResponse
import me.blzr.gda.jarfixture.model.ListItemsRequest
import me.blzr.gda.jarfixture.model.ListItemsResponse

/** A generated service client in miniature: its methods name every operation's request and response. */
interface ShopClient {
    fun createItem(request: CreateItemRequest): CreateItemResponse
    fun listItems(request: ListItemsRequest): ListItemsResponse
    fun createOrder(request: CreateOrderRequest): CreateOrderResponse
}
