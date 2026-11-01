package com.oneconnect.demoapp.adapter

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.appcompat.app.AlertDialog
import androidx.recyclerview.widget.RecyclerView
import com.bumptech.glide.Glide
import com.bumptech.glide.load.engine.DiskCacheStrategy
import com.oneconnect.demoapp.R
import com.oneconnect.demoapp.activities.Status
import com.oneconnect.demoapp.databinding.ItemProServerBinding
import top.oneconnectapi.app.OneConnectServer

class ProServerAdapter(
    private val servers: List<OneConnectServer>,
    private val onItemClick: (OneConnectServer) -> Unit
) : RecyclerView.Adapter<ProServerAdapter.ServerViewHolder>() {

    inner class ServerViewHolder(val binding: ItemProServerBinding) :
        RecyclerView.ViewHolder(binding.root) {
        fun bind(server: OneConnectServer) {
            binding.tvServerName.text = server.country

            Glide.with(binding.ivFlag.context)
                .load(server.flagUrl)
                .placeholder(R.drawable.logo)
                .diskCacheStrategy(DiskCacheStrategy.ALL)
                .into(binding.ivFlag)

            binding.root.setOnClickListener {
                // Check if the user is premium using the Status object
                if (Status.isPremium) {
                    onItemClick(server)
                } else {
                    // Show premium dialog if they are not subscribed
                    showPremiumDialog(binding.root.context)
                }
            }
        }
    }

    private fun showPremiumDialog(context: android.content.Context) {
        AlertDialog.Builder(context)
            .setTitle("Premium Server")
            .setMessage("This is a premium server. You need to subscribe first to access it.")
            .setPositiveButton("OK") { dialog, _ ->
                dialog.dismiss()
            }
            .setCancelable(true)
            .show()
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ServerViewHolder {
        val binding = ItemProServerBinding.inflate(
            LayoutInflater.from(parent.context),
            parent,
            false
        )
        return ServerViewHolder(binding)
    }

    override fun onBindViewHolder(holder: ServerViewHolder, position: Int) {
        holder.bind(servers[position])
    }

    override fun getItemCount(): Int = servers.size
}