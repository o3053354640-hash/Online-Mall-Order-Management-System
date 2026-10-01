import { defineStore } from 'pinia'
import { cartApi } from '../api'
import type { CartItem } from '../types'

export const useCartStore = defineStore('cart', {
  state: () => ({
    items: [] as CartItem[],
  }),
  getters: {
    selectedItems(): CartItem[] {
      return this.items.filter((i) => i.selected === 1)
    },
    selectedTotal(): number {
      return this.selectedItems.reduce((sum, i) => sum + i.subtotal, 0)
    },
    selectedCount(): number {
      return this.selectedItems.reduce((sum, i) => sum + i.quantity, 0)
    },
  },
  actions: {
    async fetch() {
      this.items = await cartApi.list()
    },
  },
})
