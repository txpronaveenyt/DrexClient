package space.drexclient.wardrobe;

import net.minecraft.client.render.entity.state.PlayerEntityRenderState;
import net.minecraft.client.render.command.OrderedRenderCommandQueue;
import net.minecraft.client.render.*;
import net.minecraft.client.render.entity.feature.FeatureRenderer;
import net.minecraft.client.render.entity.feature.FeatureRendererContext;
import net.minecraft.client.render.entity.model.PlayerEntityModel;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.RotationAxis;

public final class WardrobeLayer extends FeatureRenderer<PlayerEntityRenderState,PlayerEntityModel>{
    public static final java.util.Map<PlayerEntityRenderState,SharedWardrobe.Look> states=new java.util.WeakHashMap<>();
    public WardrobeLayer(FeatureRendererContext<PlayerEntityRenderState,PlayerEntityModel> ctx){super(ctx);}
    private void quad(MatrixStack m,OrderedRenderCommandQueue buffers,Identifier id,int light,float w,float h){
        if(id==null)return;
        buffers.submitCustom(m,RenderLayers.entityCutoutNoCull(id),(entry,b)->{
        float[] x={-w,w,w,-w},y={-h,-h,h,h};int[] u={0,1,1,0},v={0,0,1,1};
        for(int i=0;i<4;i++)b.vertex(entry.getPositionMatrix(),x[i],y[i],0).color(-1).texture(u[i],v[i]).overlay(OverlayTexture.DEFAULT_UV).light(light).normal(entry,0,0,1);
        });
    }
    private void wingPanel(MatrixStack m, OrderedRenderCommandQueue buffers, Identifier id, int light, int side,
                           float start, float end, float top, float bottom) {
        float span=1.52f, x=side*(end-start)*span;
        buffers.submitCustom(m,RenderLayers.entityCutoutNoCull(id),(entry,b)->{
            float[] xs={0,x,x,0}, ys={top,top,bottom,bottom}, us={start,end,end,start};
            for(int i=0;i<4;i++)
                b.vertex(entry.getPositionMatrix(),xs[i],ys[i],0).color(-1).texture(us[i],i<2?0f:1f)
                 .overlay(OverlayTexture.DEFAULT_UV).light(light).normal(entry,0,0,1);
        });
    }
    private static final Identifier WHITE=Identifier.of("drex_cosmetics","textures/voxel.png");
    private static final int[][] FACES={{0,1,3,2},{5,4,6,7},{4,0,2,6},{1,5,7,3},{4,5,1,0},{2,3,7,6}};
    private static final int[][] NORMAL={{0,0,-1},{0,0,1},{-1,0,0},{1,0,0},{0,-1,0},{0,1,0}};
    private void box(MatrixStack m,OrderedRenderCommandQueue buffers,int light,float x,float y,float z,float w,float h,float d,int rgb){
        buffers.submitCustom(m,RenderLayers.entityCutoutNoCull(WHITE),(entry,b)->{
            for(int face=0;face<6;face++){
                int[] n=NORMAL[face];
                for(int corner:FACES[face]){
                    float px=x+((corner&1)==0?-w:w)/2,py=y+((corner&2)==0?-h:h)/2,pz=z+((corner&4)==0?-d:d)/2;
                    b.vertex(entry.getPositionMatrix(),px,py,pz).color(0xff000000|rgb).texture(.5f,.5f)
                     .overlay(OverlayTexture.DEFAULT_UV).light(light).normal(entry,n[0],n[1],n[2]);
                }
            }
        });
    }
    private void feather(MatrixStack m,OrderedRenderCommandQueue b,int light,int side,float x,float y,float z,float length,float tilt,int color){
        m.push();m.translate(side*x,y,z);m.multiply(RotationAxis.POSITIVE_Z.rotationDegrees(side*tilt));
        box(m,b,light,side*length/2,0,0,length,.065f,.09f,color);
        box(m,b,light,side*length*.91f,.017f,.01f,length*.19f,.04f,.055f,color);m.pop();
    }
    private void pet(MatrixStack m,OrderedRenderCommandQueue b,int light,String id,double beat){
        if(id==null)return;
        int c=id.equals("fox")?0xe88647:id.equals("panda")?0xe9eae4:id.equals("bee")?0xffc93b:0x63d6ed;
        int dark=id.equals("fox")?0x683728:0x383343;
        m.push();m.translate(.63,-.2+.05*beat,.08);m.multiply(RotationAxis.POSITIVE_Y.rotationDegrees((float)beat*12));
        box(m,b,light,0,.08f,.03f,.23f,.18f,.28f,c);
        box(m,b,light,0,-.025f,-.085f,.25f,.20f,.20f,c);
        for(int sign:new int[]{-1,1}){
            box(m,b,light,sign*.065f,-.035f,-.189f,.049f,.043f,.014f,dark);
            if(id.equals("bee")||id.equals("wisp")){
                m.push();m.translate(sign*.12,0,.05);m.multiply(RotationAxis.POSITIVE_Z.rotationDegrees(sign*(float)(20+beat*24)));
                box(m,b,light,sign*.08f,-.035f,0,.16f,.027f,.105f,0xb6faff);m.pop();
            }else{
                box(m,b,light,sign*.085f,-.145f,-.06f,.065f,id.equals("fox")?.11f:.065f,.07f,dark);
                box(m,b,light,sign*.08f,.19f,.08f,.065f,.09f,.08f,dark);
            }
        }
        if(id.equals("fox"))box(m,b,light,0,.065f,.224f,.09f,.09f,.18f,0xf4d8b3);
        if(id.equals("bee"))box(m,b,light,0,.08f,.09f,.235f,.184f,.04f,dark);
        m.pop();
    }
    private void wings(MatrixStack m, OrderedRenderCommandQueue buffers, Identifier id, int light, double beat,String style) {
        if(id==null)return;
        for(int side=-1;side<=1;side+=2){
            m.push();
            m.translate(side*.09,.10,.18);
            m.multiply(RotationAxis.POSITIVE_Y.rotationDegrees((float)(-side*(16+10*beat))));
            m.multiply(RotationAxis.POSITIVE_Z.rotationDegrees((float)(side*3*beat)));
            int color="starfall".equals(style)?0xffb14d:"phoenix".equals(style)?0xd9444c:"onyx".equals(style)?0xa777c8:"aurora".equals(style)?0x60dcaf:0x69dfff;
            feather(m,buffers,light,side,0,.06f,0,.78f,-37,color);
            wingPanel(m,buffers,id,light,side,0,.44f,-.70f,.76f);
            m.translate(side*.44f*1.52f,0,0);
            m.multiply(RotationAxis.POSITIVE_Y.rotationDegrees((float)(-side*(19-8*beat))));
            feather(m,buffers,light,side,0,-.35f,.035f,.89f,10,color);
            for(int i=0;i<3;i++)feather(m,buffers,light,side,.09f+i*.22f,-.30f+i*.04f,.03f+i*.045f,.49f-i*.035f,48,color);
            wingPanel(m,buffers,id,light,side,.44f,1,-.70f,.76f);
            m.pop();
        }
    }
    private void sparks(MatrixStack m,OrderedRenderCommandQueue buffers,float age){
        for(int side=-1;side<=1;side+=2){
            for(int i=0;i<6;i++){
                float phase=(age/32f+i*.381966f+(side+1)*.13f)%1f;
                float size=.045f*(float)Math.sin(Math.PI*phase);
                float x=side*(.38f+i*.19f+.08f*(float)Math.sin(phase*5+i));
                box(m,buffers,0xf000f0,x,.12f+phase*phase*1.55f,.43f+i*.033f,
                    size,size*1.65f,size,i%2==0?0xffaf42:0xffe5a3);
            }
        }
    }
    @Override public void render(MatrixStack m,OrderedRenderCommandQueue b,int light,PlayerEntityRenderState p,float yaw,float pitch){
        if(p.invisible||p.spectator)return;
        SharedWardrobe.Look l=states.get(p);if(l==null)return;
        double beat=Math.sin(p.age*.18);
        m.push();getContextModel().body.applyTransform(m);wings(m,b,l.textures.get("wings"),light,beat,l.items.get("wings"));m.pop();
        if("starfall".equals(l.items.get("wings")))sparks(m,b,p.age);
        pet(m,b,light,l.items.get("pet"),beat);
    }
}
