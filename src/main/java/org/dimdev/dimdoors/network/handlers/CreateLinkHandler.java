package org.dimdev.dimdoors.network.handlers;

import cpw.mods.fml.common.network.simpleimpl.IMessage;
import cpw.mods.fml.common.network.simpleimpl.IMessageHandler;
import cpw.mods.fml.common.network.simpleimpl.MessageContext;
import org.dimdev.dimdoors.core.PocketManager;
import org.dimdev.dimdoors.network.packets.CreateLinkPacket;

public class CreateLinkHandler implements IMessageHandler<CreateLinkPacket, IMessage> {
    public CreateLinkHandler() {}

    @Override
    public IMessage onMessage(CreateLinkPacket message, MessageContext ctx) {
        PocketManager.getLinkWatcher().onCreated(message.getClientLinkData());

        return null;
    }
}
