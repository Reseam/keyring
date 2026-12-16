// SPDX-FileCopyrightText: 2026 Reseam contributors <https://reseam.app>
// SPDX-License-Identifier: AGPL-3.0-or-later

package app.reseam.keyring

import android.accounts.Account
import android.app.Activity
import android.app.AlertDialog
import android.icu.text.ListFormatter
import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.ListView
import android.widget.TextView

/** The accounts on this phone and the apps that use them, opened from the [LauncherIcon]. */
class AccountsActivity : Activity() {
    private val accounts by lazy { GoogleAccounts(this) }
    private val rows = Rows()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.accounts)
        findViewById<ListView>(R.id.accounts).apply {
            emptyView = this@AccountsActivity.findViewById(R.id.empty)
            adapter = rows
            setOnItemClickListener { _, _, position, _ -> askToRemove(rows.accounts[position]) }
        }
    }

    override fun onResume() {
        super.onResume()
        load()
    }

    private fun load() {
        rows.accounts = accounts.list()
        rows.notifyDataSetChanged()
    }

    private fun askToRemove(account: Account) {
        AlertDialog.Builder(this)
            .setTitle(getString(R.string.remove_account, account.name))
            .setMessage(R.string.remove_account_message)
            .setPositiveButton(R.string.remove) { _, _ ->
                accounts.remove(account)
                load()
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun usedBy(account: Account): String {
        val clients = accounts.clients(account).map { it.name }
        return if (clients.isEmpty()) getString(R.string.used_by_none) else getString(R.string.used_by, ListFormatter.getInstance().format(clients))
    }

    private inner class Rows : BaseAdapter() {
        var accounts = emptyList<Account>()

        override fun getCount() = accounts.size

        override fun getItem(position: Int) = accounts[position]

        override fun getItemId(position: Int) = position.toLong()

        override fun getView(position: Int, recycled: View?, parent: ViewGroup): View {
            val row = recycled ?: layoutInflater.inflate(android.R.layout.simple_list_item_2, parent, false)
            row.findViewById<TextView>(android.R.id.text1).text = accounts[position].name
            row.findViewById<TextView>(android.R.id.text2).text = usedBy(accounts[position])
            return row
        }
    }
}
